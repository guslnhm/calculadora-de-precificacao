package com.precificacao.precificacao.painel.custos;

import com.precificacao.precificacao.painel.FonteFinanceiro;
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
                         List<String> lojasSemId, String fonte, List<Linha> outros, BigDecimal totalOutros,
                         BigDecimal ficaComALoja) {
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
    private FonteFinanceiro financeiro;

    public CustosService(BaseHistoricaService base, PainelRepository repo) {
        this.base = base;
        this.repo = repo;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setFinanceiro(FonteFinanceiro financeiro) {
        this.financeiro = financeiro;
    }

    /** Ids do Portal (curtos) das lojas do painel: merchant pelo cadastro, loja só do BI pelos apelidos da operação. */
    List<String> idsPortal(List<String> chaves, List<String> semId) {
        Map<String, List<String>> porChave = idsPortalPorChave(chaves);
        Set<String> out = new LinkedHashSet<>();
        for (String chave : chaves) {
            List<String> ids = porChave.getOrDefault(chave, List.of());
            if (ids.isEmpty()) {
                semId.add(chave);
            }
            out.addAll(ids);
        }
        return new ArrayList<>(out);
    }

    /** Ids do Portal de cada loja (lista vazia quando a loja ainda não tem o id ligado). Lê os cadastros uma vez só. */
    public Map<String, List<String>> idsPortalPorChave(java.util.Collection<String> chaves) {
        Map<String, String> porShort = repo.shortIds();
        List<PainelRepository.Alias> aliases = repo.aliases();
        List<PainelRepository.OperacaoBi> ops = repo.operacoesBi();
        Map<String, List<String>> out = new java.util.LinkedHashMap<>();
        for (String chave : chaves) {
            Set<String> ids = new LinkedHashSet<>();
            if (chave.startsWith("bi:")) {
                int op = Integer.parseInt(chave.substring(3));
                aliases.stream().filter(a -> a.idOperacao() == op && a.shortId() != null && !a.shortId().isBlank())
                        .forEach(a -> ids.add(a.shortId().trim()));
            } else if (!chave.startsWith("99:")) {
                porShort.forEach((s, m) -> {
                    if (chave.equals(m)) {
                        ids.add(s);
                    }
                });
                ops.stream().filter(o -> chave.equals(o.merchantId()))
                        .forEach(o -> aliases.stream().filter(a -> a.idOperacao() == o.idOperacao()
                                        && a.shortId() != null && !a.shortId().isBlank())
                                .forEach(a -> ids.add(a.shortId().trim())));
            }
            out.put(chave, new ArrayList<>(ids));
        }
        return out;
    }

    public Custos custos(String chave, LocalDate inicio, LocalDate fim) {
        List<String> merchants = PainelService.chavesDoGrupo(chave).stream()
                .filter(c -> c.matches("[0-9a-fA-F-]{36}")).toList();
        if (financeiro != null && !merchants.isEmpty()) {
            // só a API: sem lançamentos no período (semana ainda não fechada pelo iFood, loja sem o app), fica vazio
            // em vez de cair no relatório de pedidos
            Map<String, FonteFinanceiro.Resumo> r = financeiro.resumo(merchants, inicio, fim);
            return doFinanceiro(r, r.isEmpty() ? List.of() : financeiro.grupos(merchants, inicio, fim), inicio, fim,
                    merchants.stream().filter(m -> !r.containsKey(m)).toList());
        }
        return doRelatorio(chave, inicio, fim);
    }

    /** Classificação de cada lançamento do Financeiro em custo fixo, custo variável ou outros ajustes. */
    enum Tipo { VENDA, FIXO, VARIAVEL, OUTRO, IGNORAR }

    record Classe(Tipo tipo, String chave, String nome, String detalhe) {
    }

    static Classe classificar(String nome, String descricao, boolean impacto) {
        String n = nome == null ? "" : nome.toUpperCase(java.util.Locale.ROOT);
        String d = descricao == null ? "" : descricao.toUpperCase(java.util.Locale.ROOT);
        String txt = semAcento(n + " " + d);
        if ("STORE_SUBSIDY".equals(n)) {
            if (d.contains("DELIVERY")) {
                return new Classe(Tipo.VARIAVEL, "entregaLoja", "Entrega grátis bancada pela loja", "promoção de entrega da loja");
            }
            if (d.contains("CART")) {
                return new Classe(Tipo.VARIAVEL, "cupomLoja", "Cupons no carrinho", "cupons bancados pela loja");
            }
            return new Classe(Tipo.VARIAVEL, "descontoItem", "Desconto no item", "promoção em itens bancada pela loja");
        }
        if (com.precificacao.precificacao.ifood.financeiro.FinanceiroPeriodos.VENDAS.contains(n)) {
            return new Classe(Tipo.VENDA, null, null, null);
        }
        if (!impacto) {
            return new Classe(Tipo.IGNORAR, null, null, null);
        }
        if (txt.contains("ANUNCIO") || txt.matches(".*\\bADS\\b.*") || txt.contains("PUBLICIDADE")) {
            return new Classe(Tipo.VARIAVEL, "anuncios", "Anúncios", "pacote de anúncios / iFood Ads");
        }
        if (n.contains("COMMISSION")) {
            return new Classe(Tipo.FIXO, "comissao", "Comissão", "comissão do plano sobre cada venda");
        }
        if (n.contains("PAYMENT_TRANSACTION")) {
            return new Classe(Tipo.FIXO, "taxaTransacao", "Taxa de transação", "taxa sobre pagamentos online");
        }
        if (n.contains("ANTICIPATION")) {
            return new Classe(Tipo.FIXO, "antecipacao", "Antecipação", "taxa do plano de repasse antecipado");
        }
        if (n.contains("DELIVERY_REQUEST") || n.contains("LOGISTIC")) {
            return new Classe(Tipo.FIXO, "entregaDemanda", "Entrega sob demanda", "entregas pedidas ao iFood");
        }
        if (txt.contains("MENSALIDADE") || txt.contains("MONTHLY") || txt.contains("SUBSCRIPTION")) {
            return new Classe(Tipo.FIXO, "mensalidade", "Mensalidade", "mensalidade do plano");
        }
        String rotulo = nome == null || nome.isBlank() ? "Outros" : nome;
        return new Classe(Tipo.OUTRO, "outro:" + rotulo, rotulo, descricao == null || descricao.isBlank() ? null : descricao);
    }

    private static String semAcento(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    Custos doFinanceiro(Map<String, FonteFinanceiro.Resumo> resumos, List<FonteFinanceiro.Grupo> grupos,
                        LocalDate inicio, LocalDate fim, List<String> semDados) {
        BigDecimal vendas = BigDecimal.ZERO, fica = BigDecimal.ZERO, liquido = BigDecimal.ZERO;
        for (FonteFinanceiro.Resumo r : resumos.values()) {
            vendas = vendas.add(r.vendas());
            fica = fica.add(r.repasse());
            liquido = liquido.add(r.liquido());
        }
        Map<String, Linha> fixos = new java.util.LinkedHashMap<>(), vars = new java.util.LinkedHashMap<>(),
                outros = new java.util.LinkedHashMap<>();
        BigDecimal promoIfood = BigDecimal.ZERO;
        for (FonteFinanceiro.Grupo g : grupos) {
            if ("IFOOD_SUBSIDY".equals(g.nome())) {
                promoIfood = promoIfood.add(g.valor());
            }
            Classe c = classificar(g.nome(), g.descricao(), g.impacto());
            Map<String, Linha> alvo = switch (c.tipo()) {
                case FIXO -> fixos;
                case VARIAVEL -> vars;
                case OUTRO -> outros;
                default -> null;
            };
            if (alvo == null) {
                continue;
            }
            // custos vêm negativos do iFood: na tela ficam positivos; outros ajustes mantêm o sinal (crédito > 0)
            BigDecimal v = c.tipo() == Tipo.OUTRO ? g.valor() : g.valor().negate();
            alvo.merge(c.chave(), new Linha(c.chave(), c.nome(), v, null, c.detalhe()),
                    (a, b) -> new Linha(a.chave(), a.nome(), a.valor().add(b.valor()), null, a.detalhe()));
        }
        final BigDecimal base = vendas;
        java.util.function.Function<Map<String, Linha>, List<Linha>> lista = m -> m.values().stream()
                .filter(l -> l.valor().signum() != 0)
                .map(l -> new Linha(l.chave(), l.nome(), l.valor(), pct(l.valor(), base), l.detalhe()))
                .sorted(java.util.Comparator.comparing((Linha l) -> l.valor().abs()).reversed()).toList();
        List<Linha> lf = lista.apply(fixos), lv = lista.apply(vars), lo = lista.apply(outros);
        BigDecimal tf = lf.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tv = lv.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal to = lo.stream().map(Linha::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Custos(inicio, fim, 0, vendas, liquido, lf, tf, pct(tf, vendas), lv, tv, pct(tv, vendas), promoIfood,
                List.of(), semDados, "FINANCEIRO", lo, to, fica);
    }

    Custos doRelatorio(String chave, LocalDate inicio, LocalDate fim) {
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
                marketing, totalMkt, pct(totalMkt, itens), s[6], FALTAM, semId, "RELATORIO_PEDIDOS", List.of(),
                BigDecimal.ZERO, null);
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
