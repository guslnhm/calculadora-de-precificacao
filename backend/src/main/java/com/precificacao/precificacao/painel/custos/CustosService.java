package com.precificacao.precificacao.painel.custos;

import com.precificacao.precificacao.painel.PainelRepository;
import com.precificacao.precificacao.painel.PainelService;
import com.precificacao.precificacao.painel.base.BaseHistoricaService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Custos do iFood no período, em custos fixos (taxas do iFood: campos "plataforma") e custos variáveis
 * (promoções da loja: campos "marketing"), lidos do relatório de pedidos do Portal (tabela pedidos da base histórica).
 *
 * Versão parcial, até o módulo Financeiro do iFood ser liberado: o relatório traz comissão e taxa de transação
 * numa coluna só ("taxas e comissões") e as promoções da loja num valor só (cupom e desconto no item juntos), e
 * não traz antecipação, anúncios nem mensalidade.
 *
 * Conta os pedidos concluídos e os com cancelamento parcial; cancelados ficam de fora.
 * Valor líquido do relatório = itens − promoções da loja − taxas e comissões.
 */
@Service
public class CustosService {

    public record Linha(String chave, String nome, BigDecimal valor, BigDecimal percentual, String detalhe) {
    }

    public record Custos(LocalDate inicio, LocalDate fim, int pedidos, BigDecimal faturamentoItens,
                         BigDecimal valorLiquido, List<Linha> plataforma, BigDecimal totalPlataforma,
                         BigDecimal percentualPlataforma, List<Linha> marketing, BigDecimal totalMarketing,
                         BigDecimal percentualMarketing, BigDecimal promocoesIfood, List<String> faltam,
                         List<String> lojasSemId, String fonte) {
    }

    static final List<String> FALTAM = List.of(
            "Taxa de antecipação (plano de repasse)",
            "Anúncios (pacote de anúncios / iFood Ads)",
            "Mensalidade do plano",
            "Separar comissão de taxa de transação",
            "Separar cupom de desconto no item",
            "Ocorrências e cobranças avulsas");

    private final BaseHistoricaService base;
    private final PainelRepository repo;

    public CustosService(BaseHistoricaService base, PainelRepository repo) {
        this.base = base;
        this.repo = repo;
    }

    /** Ids do Portal (curtos) das lojas do painel: merchant pelo cadastro, loja só do BI pelos apelidos da operação. */
    List<String> idsPortal(List<String> chaves, List<String> semId) {
        Map<String, String> porShort = repo.shortIds();
        List<PainelRepository.Alias> aliases = repo.aliases();
        List<PainelRepository.OperacaoBi> ops = repo.operacoesBi();
        Set<String> out = new LinkedHashSet<>();
        for (String chave : chaves) {
            int antes = out.size();
            if (chave.startsWith("bi:")) {
                int op = Integer.parseInt(chave.substring(3));
                aliases.stream().filter(a -> a.idOperacao() == op && a.shortId() != null && !a.shortId().isBlank())
                        .forEach(a -> out.add(a.shortId().trim()));
            } else if (!chave.startsWith("99:")) {
                porShort.forEach((s, m) -> {
                    if (chave.equals(m)) {
                        out.add(s);
                    }
                });
                ops.stream().filter(o -> chave.equals(o.merchantId()))
                        .forEach(o -> aliases.stream().filter(a -> a.idOperacao() == o.idOperacao()
                                        && a.shortId() != null && !a.shortId().isBlank())
                                .forEach(a -> out.add(a.shortId().trim())));
            }
            if (out.size() == antes) {
                semId.add(chave);
            }
        }
        return new ArrayList<>(out);
    }

    public Custos custos(String chave, LocalDate inicio, LocalDate fim) {
        List<String> semId = new ArrayList<>();
        List<String> ids = idsPortal(PainelService.chavesDoGrupo(chave), semId);
        BigDecimal[] s = new BigDecimal[8];
        java.util.Arrays.fill(s, BigDecimal.ZERO);
        int[] pedidos = {0};
        if (!ids.isEmpty() && base.configurada()) {
            base.naBase(c -> {
                try (PreparedStatement ps = c.prepareStatement("""
                        SELECT count(*),
                               coalesce(sum(p.valor_itens), 0),
                               coalesce(sum(-p.taxas_comissoes), 0),
                               coalesce(sum(p.incentivo_prom_loja), 0),
                               coalesce(sum(%s), 0),
                               coalesce(sum(%s), 0),
                               coalesce(sum(p.valor_liquido), 0),
                               coalesce(sum(p.incentivo_prom_ifood), 0),
                               coalesce(sum(p.valor_itens_cancelados) FILTER (WHERE p.status_final_pedido = 'CANCELAMENTO PARCIAL'), 0)
                        FROM public.pedidos p
                        WHERE p.id_loja::text = ANY (?)
                          AND p.data_hora_pedido >= ? AND p.data_hora_pedido < ?
                          AND p.status_final_pedido IN ('CONCLUIDO', 'CANCELAMENTO PARCIAL')""".formatted(
                        numero("p.incentivo_prom_rede"), numero("p.frete_cobrado_demanda")))) {
                    ps.setArray(1, c.createArrayOf("text", ids.toArray()));
                    ps.setObject(2, inicio.atStartOfDay());
                    ps.setObject(3, fim.plusDays(1).atStartOfDay());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            pedidos[0] = rs.getInt(1);
                            for (int i = 0; i < 8; i++) {
                                BigDecimal v = rs.getBigDecimal(i + 2);
                                s[i] = v == null ? BigDecimal.ZERO : v;
                            }
                        }
                    }
                }
                return null;
            });
        }
        BigDecimal itens = s[0].subtract(s[7]);
        BigDecimal taxas = s[1];
        BigDecimal promoLoja = s[2];
        BigDecimal promoRede = s[3];
        BigDecimal demanda = s[4];
        List<Linha> plataforma = new ArrayList<>();
        plataforma.add(new Linha("taxas", "Comissão + taxa de transação", taxas, pct(taxas, itens),
                "coluna \"taxas e comissões\" do relatório de pedidos"));
        if (demanda.signum() != 0) {
            plataforma.add(new Linha("entregaDemanda", "Entrega sob demanda", demanda, pct(demanda, itens),
                    "frete cobrado pela entrega sob demanda"));
        }
        List<Linha> marketing = new ArrayList<>();
        marketing.add(new Linha("promocoesLoja", "Promoções e cupons da loja", promoLoja, pct(promoLoja, itens),
                "desconto no item + cupons bancados pela loja"));
        if (promoRede.signum() != 0) {
            marketing.add(new Linha("promocoesRede", "Promoções da rede", promoRede, pct(promoRede, itens),
                    "bancadas pela rede/franquia"));
        }
        BigDecimal totalPlat = plataforma.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalMkt = marketing.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Custos(inicio, fim, pedidos[0], itens, s[5], plataforma, totalPlat, pct(totalPlat, itens),
                marketing, totalMkt, pct(totalMkt, itens), s[6], FALTAM, semId, "RELATORIO_PEDIDOS");
    }

    /** Colunas que a base guarda como texto ("12,50", "R$ 3"): vira número, vazio vira nulo. */
    static String numero(String coluna) {
        return "nullif(regexp_replace(replace(coalesce(" + coluna + "::text, ''), ',', '.'), '[^0-9.-]', '', 'g'), '')::numeric";
    }

    static BigDecimal pct(BigDecimal v, BigDecimal base) {
        if (v == null || base == null || base.signum() == 0) {
            return null;
        }
        return v.divide(base, 4, RoundingMode.HALF_UP);
    }
}
