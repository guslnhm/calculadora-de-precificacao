package com.precificacao.precificacao.painel.selosuper;

import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.painel.PainelRepository;
import com.precificacao.precificacao.painel.PainelService;
import com.precificacao.precificacao.painel.base.BaseHistoricaService;
import com.precificacao.precificacao.painel.custos.CustosService;
import com.precificacao.precificacao.painel.selosuper.SeloSuperRegras.Farol;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Selo Super do iFood por loja: nível registrado pela equipe (o oficial só existe no Portal do Parceiro) e como a loja
 * está, nos últimos 90 dias até ontem, em cada critério do nível 5.
 *
 * Fontes: pedidos concluídos pelo Analytics (painel_dia); cancelamentos evitáveis pela loja também pelo Analytics,
 * por origem e motivo (painel_cancelamento); nota e avaliações pela API de avaliações do iFood.
 * Chamados por erro no pedido não saem de nenhuma API.
 */
@Service
public class SeloSuperService {

    public record Criterio(String id, String nome, BigDecimal valor, String unidade, BigDecimal meta, String regra,
                           Farol farol, String fonte, String detalhe) {
    }

    public record NivelRegistrado(LocalDate competencia, int nivel, String registradoPor, OffsetDateTime registradoEm) {
    }

    public record Motivo(String origem, String motivo, int quantidade) {
    }

    public record LojaSuper(String chave, String nome, Integer nivel, LocalDate competenciaNivel, boolean nivelEmDia,
                            List<NivelRegistrado> historico, LocalDate proximaAtualizacao, long diasParaAtualizacao,
                            LocalDate janelaInicio, LocalDate janelaFim, LocalDate relatorioAte, List<Criterio> criterios,
                            Farol situacao, List<Motivo> cancelamentosLoja, String avaliacoesStatus,
                            OffsetDateTime avaliacoesEm) {
    }

    public record Carteira(LocalDate competenciaVigente, LocalDate proximaAtualizacao, long diasParaAtualizacao,
                           LocalDate janelaInicio, LocalDate janelaFim, List<LojaSuper> lojas,
                           Map<String, Integer> avaliacoes) {
    }

    /** Números do relatório de pedidos de uma loja na janela. */
    static final class Relatorio {
        int total;
        int concluidos;
        int cancelados;
        int canceladosLoja;
        LocalDate ate;
        final Map<String, Motivo> motivos = new LinkedHashMap<>();

        void somar(String status, String origem, String motivo, int n, LocalDate ultimo) {
            total += n;
            if ("CANCELADO".equals(status)) {
                cancelados += n;
                if (SeloSuperRegras.canceladoPelaLoja(origem, motivo)) {
                    canceladosLoja += n;
                    String k = (origem == null ? "" : origem) + "|" + (motivo == null ? "" : motivo);
                    Motivo m = motivos.get(k);
                    motivos.put(k, new Motivo(origem, motivo == null || motivo.isBlank() ? "(sem motivo)" : motivo,
                            (m == null ? 0 : m.quantidade()) + n));
                }
            } else if ("CONCLUIDO".equals(status) || "CANCELAMENTO PARCIAL".equals(status)) {
                concluidos += n;
            }
            if (ultimo != null && (ate == null || ultimo.isAfter(ate))) {
                ate = ultimo;
            }
        }

        void juntar(Relatorio r) {
            total += r.total;
            concluidos += r.concluidos;
            cancelados += r.cancelados;
            canceladosLoja += r.canceladosLoja;
            if (r.ate != null && (ate == null || r.ate.isAfter(ate))) {
                ate = r.ate;
            }
            r.motivos.forEach((k, m) -> motivos.merge(k, m, (a, b) -> new Motivo(a.origem(), a.motivo(), a.quantidade() + b.quantidade())));
        }
    }

    private final PainelService painel;
    private final PainelRepository painelRepo;
    private final CustosService custos;
    private final BaseHistoricaService base;
    private final SeloSuperRepository repo;
    private final Clock clock;
    private final ZoneId zona;

    public SeloSuperService(PainelService painel, PainelRepository painelRepo, CustosService custos, BaseHistoricaService base,
                            SeloSuperRepository repo, Clock clock, IfoodProperties ifood) {
        this.painel = painel;
        this.painelRepo = painelRepo;
        this.custos = custos;
        this.base = base;
        this.repo = repo;
        this.clock = clock;
        this.zona = ifood.zona();
    }

    LocalDate hoje() {
        return LocalDate.now(clock.withZone(zona));
    }

    public LojaSuper loja(String chave) {
        String nome = painel.opcoesLojas().stream().filter(o -> o.chave().equals(chave)).map(PainelService.OpcaoLoja::nome)
                .findFirst().orElse(chave);
        return calcular(Map.of(chave, nome), true).get(0);
    }

    public Carteira carteira() {
        Set<String> inativas = painelRepo.lojasInativas();
        Map<String, String> lojas = new LinkedHashMap<>();
        for (PainelService.OpcaoLoja o : painel.opcoesLojas()) {
            if (PainelService.IFOOD.equals(o.plataforma()) && !o.chave().startsWith("99:") && !inativas.contains(o.chave())) {
                lojas.put(o.chave(), o.nome());
            }
        }
        List<LojaSuper> out = calcular(lojas, false);
        Map<String, Integer> av = new LinkedHashMap<>();
        repo.avaliacoes().values().forEach(a -> av.merge(a.status(), 1, Integer::sum));
        LocalDate hoje = hoje();
        LocalDate prox = SeloSuperRegras.proximaAtualizacao(hoje);
        LocalDate fim = hoje.minusDays(1);
        return new Carteira(SeloSuperRegras.competenciaVigente(hoje), prox, ChronoUnit.DAYS.between(hoje, prox),
                fim.minusDays(SeloSuperRegras.DIAS_JANELA - 1), fim, out, av);
    }

    public void salvarNivel(String chave, LocalDate competencia, Integer nivel, String usuario) {
        if (competencia.getDayOfMonth() != SeloSuperRegras.DIA_ATUALIZACAO) {
            throw new IllegalArgumentException("A competência é sempre um dia 10");
        }
        if (nivel != null && (nivel < 1 || nivel > 5)) {
            throw new IllegalArgumentException("Nível vai de 1 a 5");
        }
        repo.salvarNivel(chave, competencia, nivel, usuario);
    }

    List<LojaSuper> calcular(Map<String, String> lojas, boolean detalhes) {
        LocalDate hoje = hoje();
        LocalDate fim = hoje.minusDays(1);
        LocalDate ini = fim.minusDays(SeloSuperRegras.DIAS_JANELA - 1);
        LocalDate prox = SeloSuperRegras.proximaAtualizacao(hoje);
        LocalDate vigente = SeloSuperRegras.competenciaVigente(hoje);

        // pedidos concluídos e cancelados (todas as origens) pelo Analytics
        Map<String, int[]> analytics = new HashMap<>();
        String unica = lojas.size() == 1 ? lojas.keySet().iterator().next() : null;
        boolean unicaMerchant = unica != null && unica.matches("[0-9a-fA-F-]{36}");
        if (unica == null || unicaMerchant) {
            for (PainelRepository.LinhaDia d : painelRepo.dias(unica, ini, fim)) {
                int[] t = analytics.computeIfAbsent(d.merchantId(), k -> new int[2]);
                t[0] += d.pedidos();
                t[1] += d.cancelados();
            }
        }
        // cancelamentos por origem e motivo (Analytics), contados pela regra do Super
        Map<String, Relatorio> relatorios = new HashMap<>();
        if (unica == null || unicaMerchant) {
            for (PainelRepository.CancelamentoAgrupado c : painelRepo.cancelamentos(unica, ini, fim)) {
                Relatorio r = relatorios.computeIfAbsent(c.merchantId(), k -> new Relatorio());
                r.cancelados += c.quantidade();
                if (SeloSuperRegras.canceladoPelaLojaApi(c.origem(), c.codigo(), c.motivo())) {
                    r.canceladosLoja += c.quantidade();
                    String origem = SeloSuperRegras.origemLegivel(c.origem());
                    String motivo = c.motivo() == null || c.motivo().isBlank() ? "(sem motivo)" : c.motivo();
                    r.motivos.merge(origem + "|" + motivo, new Motivo(origem, motivo, c.quantidade()),
                            (a, b) -> new Motivo(a.origem(), a.motivo(), a.quantidade() + b.quantidade()));
                }
            }
        }
        // total = concluídos + cancelados (todas as origens), pelo Analytics
        relatorios.forEach((m, r) -> {
            int[] an = analytics.get(m);
            r.total = an == null ? r.cancelados : an[0] + an[1];
        });
        for (Map.Entry<String, int[]> a : analytics.entrySet()) {
            relatorios.computeIfAbsent(a.getKey(), k -> {
                Relatorio r = new Relatorio();
                r.total = a.getValue()[0] + a.getValue()[1];
                return r;
            });
        }
        Map<String, List<SeloSuperRepository.Nivel>> niveis = repo.niveis(hoje);
        Map<String, SeloSuperRepository.Avaliacao> avaliacoes = repo.avaliacoes();

        List<LojaSuper> out = new ArrayList<>();
        for (Map.Entry<String, String> e : lojas.entrySet()) {
            String chave = e.getKey();
            int[] an = analytics.get(chave);
            Relatorio rel = relatorios.get(chave);
            SeloSuperRepository.Avaliacao av = avaliacoes.get(chave);
            List<Criterio> cs = criterios(an, rel, av);
            List<SeloSuperRepository.Nivel> ns = niveis.getOrDefault(chave, List.of());
            SeloSuperRepository.Nivel atual = ns.isEmpty() ? null : ns.get(0);
            List<NivelRegistrado> hist = detalhes
                    ? ns.stream().limit(12).map(n -> new NivelRegistrado(n.competencia(), n.nivel(), n.registradoPor(), n.registradoEm())).toList()
                    : List.of();
            List<Motivo> motivos = detalhes && rel != null
                    ? rel.motivos.values().stream().sorted(Comparator.comparingInt(Motivo::quantidade).reversed()).limit(8).toList()
                    : List.of();
            out.add(new LojaSuper(chave, e.getValue(), atual == null ? null : atual.nivel(),
                    atual == null ? null : atual.competencia(), atual != null && !atual.competencia().isBefore(vigente),
                    hist, prox, ChronoUnit.DAYS.between(hoje, prox), ini, fim, null, cs,
                    SeloSuperRegras.pior(cs.stream().map(Criterio::farol).toList()), motivos,
                    av == null ? null : av.status(), av == null ? null : av.atualizadoEm()));
        }
        return out;
    }

    static List<Criterio> criterios(int[] analytics, Relatorio rel, SeloSuperRepository.Avaliacao av) {
        List<Criterio> cs = new ArrayList<>();
        Integer pedidos = analytics != null ? Integer.valueOf(analytics[0]) : null;
        cs.add(new Criterio("pedidos", "Pedidos concluídos", pedidos == null ? null : BigDecimal.valueOf(pedidos), "pedidos",
                BigDecimal.valueOf(SeloSuperRegras.MIN_PEDIDOS), "MIN", SeloSuperRegras.minimo(pedidos, SeloSuperRegras.MIN_PEDIDOS),
                analytics != null ? "Analytics iFood" : null, null));

        boolean temAv = av != null && "OK".equals(av.status());
        Integer total = temAv ? av.total() : null;
        cs.add(new Criterio("avaliacoes", "Avaliações recebidas", total == null ? null : BigDecimal.valueOf(total), "avaliacoes",
                BigDecimal.valueOf(SeloSuperRegras.MIN_AVALIACOES), "MIN", SeloSuperRegras.minimo(total, SeloSuperRegras.MIN_AVALIACOES),
                temAv ? "API de avaliações iFood" : null, semAvaliacao(av)));
        BigDecimal nota = temAv ? av.nota() : null;
        cs.add(new Criterio("nota", "Nota média", nota, "nota", SeloSuperRegras.MIN_NOTA, "MIN", SeloSuperRegras.nota(nota),
                temAv ? "API de avaliações iFood" : null, semAvaliacao(av)));

        boolean temCanc = rel != null && rel.total > 0;
        BigDecimal canc = temCanc ? SeloSuperRegras.taxa(rel.canceladosLoja, rel.total) : null;
        String detCanc = !temCanc ? "sem pedidos do Analytics no período"
                : rel.canceladosLoja + " de " + rel.total + " pedidos cancelados por responsabilidade da loja"
                + (rel.cancelados > 0 ? "; contando todas as origens: " + porcento(SeloSuperRegras.taxa(rel.cancelados, rel.total)) : "");
        cs.add(new Criterio("cancelamento", "Cancelamentos evitáveis pela loja", canc, "pct", SeloSuperRegras.MAX_CANCELAMENTO,
                "MAX", SeloSuperRegras.maximo(canc, SeloSuperRegras.MAX_CANCELAMENTO), temCanc ? "Analytics iFood" : null,
                detCanc));

        cs.add(new Criterio("erros", "Chamados por erro no pedido", null, "pct", SeloSuperRegras.MAX_ERROS, "MAX", Farol.SEM_DADO,
                null, "o iFood não informa este número por API; confira na página do Super no Portal do Parceiro"));
        return cs;
    }

    private static String semAvaliacao(SeloSuperRepository.Avaliacao av) {
        if (av == null) {
            return "ainda não lido da API de avaliações";
        }
        return switch (av.status()) {
            case "OK" -> null;
            case "SEM_ACESSO" -> "a loja ainda não autorizou o app de avaliações (módulo Review)";
            default -> "falha ao ler as avaliações: " + (av.detalhe() == null ? av.status() : av.detalhe());
        };
    }

    private static String porcento(BigDecimal t) {
        return t == null ? "—" : t.multiply(BigDecimal.valueOf(100)).setScale(1, java.math.RoundingMode.HALF_UP)
                .toPlainString().replace('.', ',') + "%";
    }

    /** Relatório de pedidos da janela, agrupado por loja (uma consulta só na base histórica). */
    Map<String, Relatorio> relatorios(Collection<String> chaves, LocalDate ini, LocalDate fim) {
        Map<String, Relatorio> out = new HashMap<>();
        if (!base.configurada()) {
            return out;
        }
        Map<String, List<String>> ids = custos.idsPortalPorChave(chaves);
        Map<String, List<String>> chavesPorId = new HashMap<>();
        ids.forEach((chave, lista) -> lista.forEach(id -> chavesPorId.computeIfAbsent(id, k -> new ArrayList<>()).add(chave)));
        if (chavesPorId.isEmpty()) {
            return out;
        }
        Map<String, Relatorio> porId = new HashMap<>();
        base.naBase(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT p.id_loja::text, p.status_final_pedido, p.origem_cancelamento, p.motivo_cancelamento,
                           count(*), max(p.data_hora_pedido)
                    FROM public.pedidos p
                    WHERE p.id_loja::text = ANY (?) AND p.data_hora_pedido >= ? AND p.data_hora_pedido < ?
                    GROUP BY 1, 2, 3, 4""")) {
                ps.setArray(1, c.createArrayOf("text", chavesPorId.keySet().toArray()));
                ps.setObject(2, ini.atStartOfDay());
                ps.setObject(3, fim.plusDays(1).atStartOfDay());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Timestamp ult = rs.getTimestamp(6);
                        porId.computeIfAbsent(rs.getString(1), k -> new Relatorio()).somar(rs.getString(2), rs.getString(3),
                                rs.getString(4), rs.getInt(5), ult == null ? null : ult.toLocalDateTime().toLocalDate());
                    }
                }
            }
            return null;
        });
        ids.forEach((chave, lista) -> {
            Relatorio r = null;
            for (String id : lista) {
                Relatorio x = porId.get(id);
                if (x != null) {
                    if (r == null) {
                        r = new Relatorio();
                    }
                    r.juntar(x);
                }
            }
            if (r != null) {
                out.put(chave, r);
            }
        });
        return out;
    }
}
