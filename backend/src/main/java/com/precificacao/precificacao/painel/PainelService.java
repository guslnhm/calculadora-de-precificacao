package com.precificacao.precificacao.painel;

import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.painel.PainelRepository.Intervalo;
import com.precificacao.precificacao.painel.PainelRepository.LinhaDia;
import com.precificacao.precificacao.painel.PainelRepository.Manual;
import com.precificacao.precificacao.painel.PainelRepository.PeriodoBi;
import com.precificacao.precificacao.painel.Perdas.ChaveHora;
import com.precificacao.precificacao.painel.Perdas.Estimativa;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Números do painel por loja e período (semana seg–dom ou mês).
 *
 * Fonte de cada período: os dias do Analytics quando cobrem o período inteiro; senão o histórico do BI.
 * Conversão e repasse: lançamento manual, senão o BI. Perdas: incidentes do monitor × curva de venda por hora.
 *
 * Plataformas: iFood e 99 são calculadas separadas (o BI tem linhas das duas para a mesma operação) e o filtro
 * escolhe uma ou soma as duas (TODAS). Na 99 vale a API onde ela cobre a loja (Fonte99) e o BI antes disso.
 */
@Service
public class PainelService {

    public static final String SEMANAL = "SEMANAL";
    public static final String MENSAL = "MENSAL";
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PainelService.class);
    public static final String TODAS = "TODAS";
    public static final String IFOOD = "IFOOD";
    public static final String FOOD99 = "99FOOD";
    public static final String GRUPO = "GRUPO";

    /** Filtro de plataforma da tela: TODAS (padrão), IFOOD ou 99FOOD. */
    public static String filtro(String plataforma) {
        String n = plataforma == null ? "" : plataforma.trim().toUpperCase();
        if (n.equals(IFOOD)) {
            return IFOOD;
        }
        if (n.equals(FOOD99) || n.equals("99")) {
            return FOOD99;
        }
        return TODAS;
    }

    public record Periodo(String tipo, LocalDate inicio, LocalDate fim) {
        public long dias() {
            return ChronoUnit.DAYS.between(inicio, fim) + 1;
        }

        public Periodo anterior() {
            return SEMANAL.equals(tipo) ? semana(inicio.minusDays(7)) : mes(inicio.minusMonths(1));
        }
    }

    public static Periodo semana(LocalDate qualquerDia) {
        LocalDate ini = qualquerDia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return new Periodo(SEMANAL, ini, ini.plusDays(6));
    }

    public static Periodo mes(LocalDate qualquerDia) {
        LocalDate ini = qualquerDia.withDayOfMonth(1);
        return new Periodo(MENSAL, ini, ini.with(TemporalAdjusters.lastDayOfMonth()));
    }

    /** Números de uma loja num período. Campos nulos = sem dado. */
    public record Metricas(String fonte, Integer pedidos, BigDecimal faturamento, BigDecimal ticket,
                           Integer cancelamentos, BigDecimal taxaCancelamento, Integer novosClientes,
                           BigDecimal conversao, BigDecimal repasse, BigDecimal tempoEntrega,
                           BigDecimal incentivoLoja, Long minutosFechada, BigDecimal perdaEstimada,
                           boolean conversaoManual, boolean repasseManual, BigDecimal valorBruto,
                           BigDecimal valorLiquido, BigDecimal recebidoViaLoja, BigDecimal repassadoPlataforma,
                           BigDecimal taxaRepasse, BigDecimal custoPlataforma) {
    }

    /**
     * Valores do Portal do Parceiro no período: lançamento manual, senão a base histórica (BI).
     * repasse = líquido + recebido via loja; taxa de repasse = repasse / (bruto − repassado ao iFood);
     * custo da plataforma = 1 − taxa.
     */
    record Portal(BigDecimal conversao, BigDecimal repasse, BigDecimal bruto, BigDecimal liquido, BigDecimal recebido,
                  BigDecimal repassado, BigDecimal taxa, boolean conversaoManual, boolean repasseManual) {

        static Portal de(Manual m, PeriodoBi b) {
            boolean convManual = m != null && m.conversao() != null;
            BigDecimal conv = convManual ? m.conversao() : b == null ? null : b.conversao();
            boolean valoresManuais = m != null && (m.valorBruto() != null || m.valorLiquido() != null);
            BigDecimal bruto = null, liq = null, rec = null, repd = null, rep = null;
            boolean repManual = false;
            if (valoresManuais) {
                bruto = m.valorBruto();
                liq = m.valorLiquido();
                rec = m.recebidoViaLoja();
                repd = m.repassadoPlataforma();
                rep = liq != null ? liq.add(nz(rec)) : m.repasse();
                repManual = true;
            } else if (m != null && m.repasse() != null) {
                rep = m.repasse();
                repManual = true;
                if (b != null) {
                    bruto = b.valorBruto();
                    repd = b.repassadoPlataforma();
                }
            } else if (b != null) {
                bruto = b.valorBruto();
                liq = b.valorLiquido();
                rec = b.recebidoViaLoja();
                repd = b.repassadoPlataforma();
                rep = liq != null ? liq.add(nz(rec)) : b.repasse();
            }
            return new Portal(conv, rep, bruto, liq, rec, repd, taxaRepasse(rep, bruto, repd), convManual, repManual);
        }

        BigDecimal custo() {
            return taxa == null ? null : BigDecimal.ONE.subtract(taxa);
        }
    }

    /**
     * Repasse e valor bruto do módulo Financeiro do iFood (automáticos) no lugar do lançamento manual do Portal;
     * a conversão lançada à mão continua valendo.
     */
    static Manual comFinanceiro(Manual m, FonteFinanceiro.Resumo f, String chave, Periodo p) {
        if (f == null || f.vendas() == null || f.vendas().signum() <= 0) {
            return m;
        }
        return new Manual(chave, p.tipo(), p.inicio(), m == null ? null : m.conversao(), null,
                m == null ? null : m.atualizadoEm(), "iFood Financeiro", f.vendas(), f.liquido(), f.recebidoLoja(),
                BigDecimal.ZERO);
    }

    static BigDecimal taxaRepasse(BigDecimal repasse, BigDecimal bruto, BigDecimal repassado) {
        if (repasse == null || bruto == null) {
            return null;
        }
        BigDecimal base = bruto.subtract(nz(repassado));
        return base.signum() <= 0 ? null : repasse.divide(base, 4, RoundingMode.HALF_UP);
    }

    public record Linha(String chave, String nome, String plataforma, Metricas atual, Metricas anterior,
                        Map<String, BigDecimal> variacao, List<String> plataformas, Pronto pronto,
                        Pronto prontoAnterior) {
    }

    /**
     * % de conclusão do iFood: pedidos concluídos que a loja marcou como pronto (evento READY_TO_DELIVER da API
     * Sales) ÷ pedidos concluídos. Só iFood; null sem pedidos com o dado.
     */
    public record Pronto(int concluidos, int prontos, BigDecimal taxa) {
        static Pronto de(int[] v) {
            return v == null || v[0] == 0 ? null
                    : new Pronto(v[0], v[1], BigDecimal.valueOf(v[1]).divide(BigDecimal.valueOf(v[0]), 4, RoundingMode.HALF_UP));
        }

        static Pronto somar(List<Pronto> ps) {
            int c = 0, p = 0;
            for (Pronto x : ps) {
                if (x != null) {
                    c += x.concluidos();
                    p += x.prontos();
                }
            }
            return de(new int[]{c, p});
        }
    }

    /** Pronto por loja no período (vazio quando o filtro é só 99). */
    private Map<String, int[]> prontos(java.util.Collection<String> merchants, Periodo p, String filtro) {
        if (FOOD99.equals(filtro)) {
            return Map.of();
        }
        try {
            return repo.prontos(merchants, p.inicio(), p.fim());
        } catch (RuntimeException e) {
            log.warn("% de conclusão indisponível: {}", e.getMessage());
            return Map.of();
        }
    }

    public record Carteira(Periodo periodo, Periodo anterior, Map<String, Object> totais, List<Linha> linhas,
                           Map<String, Object> atualizacao) {
    }

    /**
     * alteracaoCardapio = houve alteração em alguma plataforma; alteracaoIfood e alteracao99 dizem em qual
     * (marcas vermelha e amarela nos gráficos do boletim).
     */
    public record PontoSerie(Periodo periodo, Metricas metricas, boolean alteracaoCardapio,
                             BigDecimal faturamentoIfood, BigDecimal faturamento99, Pronto pronto,
                             boolean alteracaoIfood, boolean alteracao99) {
    }

    /** Um dia do período: pedidos/faturamento conforme o filtro, mais a divisão por plataforma. */
    public record DiaLoja(LocalDate dia, int pedidos, int cancelados, BigDecimal faturamento,
                          Integer novosClientes, BigDecimal tempoEntrega, BigDecimal faturamentoIfood,
                          BigDecimal faturamento99) {
    }

    public record IncidenteLoja(OffsetDateTime inicio, OffsetDateTime fim, long minutos, BigDecimal perda) {
    }

    public record Loja(String chave, String nome, String plataforma, Periodo periodo, Metricas atual,
                       Metricas anterior, Map<String, BigDecimal> variacao, List<PontoSerie> serie,
                       List<DiaLoja> dias, List<IncidenteLoja> incidentes, List<Map<String, Object>> curva,
                       Map<String, Object> recordes, String filtro, List<String> plataformas,
                       Map<String, Metricas> porPlataforma) {
    }

    private final PainelRepository repo;
    private final Clock clock;
    private final ZoneId zona;
    private Fonte99 fonte99;
    private FonteFinanceiro financeiro;

    /** Módulo Financeiro do iFood: quando a loja tem lançamentos no período, repasse e bruto vêm dele. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setFinanceiro(FonteFinanceiro financeiro) {
        this.financeiro = financeiro;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setFonte99(Fonte99 fonte99) {
        this.fonte99 = fonte99;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PainelService(PainelRepository repo, Clock clock, IfoodProperties ifood) {
        this(repo, clock, ifood.zona());
    }

    public PainelService(PainelRepository repo, Clock clock, ZoneId zona) {
        this.repo = repo;
        this.clock = clock;
        this.zona = zona;
    }

    LocalDate hoje() {
        return LocalDate.now(clock.withZone(zona));
    }

    /** Período padrão: última semana fechada / último mês fechado. */
    public Periodo periodo(String tipo, LocalDate inicio) {
        String t = MENSAL.equalsIgnoreCase(tipo) ? MENSAL : SEMANAL;
        if (inicio != null) {
            return MENSAL.equals(t) ? mes(inicio) : semana(inicio);
        }
        LocalDate ontem = hoje().minusDays(1);
        return MENSAL.equals(t) ? mes(ontem.withDayOfMonth(1).minusDays(1)) : semana(ontem.minusDays(6));
    }

    // ----------------------------------------------------------------- carteira

    public Carteira carteira(String tipo, LocalDate inicio) {
        return carteira(tipo, inicio, null, TODAS);
    }

    public Carteira carteira(String tipo, LocalDate inicio, Set<String> permitidas) {
        return carteira(tipo, inicio, permitidas, TODAS);
    }

    /**
     * Carteira; com {@code permitidas} (acesso de mentorado) mostra só essas lojas, inclusive as que ainda
     * não têm números no período.
     */
    public Carteira carteira(String tipo, LocalDate inicio, Set<String> permitidas, String plataforma) {
        return carteira(tipo, inicio, permitidas, plataforma, false);
    }

    /** Para a equipe, as lojas desativadas ficam de fora (a não ser que {@code incluirInativas}). */
    public Carteira carteira(String tipo, LocalDate inicio, Set<String> permitidas, String plataforma,
                             boolean incluirInativas) {
        String f = filtro(plataforma);
        Periodo p = periodo(tipo, inicio);
        Periodo ant = p.anterior();
        Map<Periodo, Map<String, Metricas[]>> porPlat = calcularPorPlataforma(List.of(p, ant), null);
        Map<Periodo, Map<String, Metricas>> calc = escolher(porPlat, f);
        Map<String, String[]> nomes = nomes();
        Set<String> chaves = new LinkedHashSet<>(calc.get(p).keySet());
        chaves.addAll(calc.get(ant).keySet());
        if (permitidas != null) {
            chaves.retainAll(permitidas);
            chaves.addAll(permitidas);
        } else if (!incluirInativas) {
            chaves.removeAll(repo.lojasInativas());
        }
        List<Linha> linhas = new ArrayList<>();
        Map<String, int[]> prA = prontos(null, p, f), prB = prontos(null, ant, f);
        for (String c : chaves) {
            Metricas a = calc.get(p).get(c);
            Metricas b = calc.get(ant).get(c);
            String[] n = nomes.getOrDefault(c, new String[]{c, "IFOOD"});
            linhas.add(new Linha(c, n[0], n[1], a, b, variacao(a, b), plataformas(porPlat, c),
                    Pronto.de(prA.get(c)), Pronto.de(prB.get(c))));
        }
        linhas.sort(Comparator.comparing((Linha l) -> l.atual() == null || l.atual().faturamento() == null
                ? BigDecimal.ZERO : l.atual().faturamento()).reversed());
        return new Carteira(p, ant, totais(linhas), linhas, atualizacao());
    }

    private Map<String, Object> totais(List<Linha> linhas) {
        BigDecimal fat = BigDecimal.ZERO, fatAnt = BigDecimal.ZERO, perda = BigDecimal.ZERO;
        int ped = 0, pedAnt = 0, canc = 0, lojas = 0;
        long minutos = 0;
        for (Linha l : linhas) {
            if (l.atual() != null && l.atual().faturamento() != null) {
                fat = fat.add(l.atual().faturamento());
                ped += nz(l.atual().pedidos());
                canc += nz(l.atual().cancelamentos());
                lojas++;
                if (l.atual().perdaEstimada() != null) {
                    perda = perda.add(l.atual().perdaEstimada());
                    minutos += l.atual().minutosFechada() == null ? 0 : l.atual().minutosFechada();
                }
            }
            if (l.anterior() != null && l.anterior().faturamento() != null) {
                fatAnt = fatAnt.add(l.anterior().faturamento());
                pedAnt += nz(l.anterior().pedidos());
            }
        }
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("lojas", lojas);
        t.put("faturamento", fat);
        t.put("faturamentoAnterior", fatAnt);
        t.put("pedidos", ped);
        t.put("pedidosAnterior", pedAnt);
        t.put("ticket", ped == 0 ? null : fat.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP));
        t.put("cancelamentos", canc);
        t.put("minutosFechada", minutos);
        t.put("perdaEstimada", perda);
        t.put("variacaoFaturamento", pct(fat, fatAnt));
        t.put("variacaoPedidos", pct(BigDecimal.valueOf(ped), BigDecimal.valueOf(pedAnt)));
        return t;
    }

    private Map<String, Object> atualizacao() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("biImportadoEm", repo.biImportadoEm());
        return m;
    }

    // ----------------------------------------------------------------- loja

    public Loja loja(String chave, String tipo, LocalDate inicio, int quantos) {
        return loja(chave, tipo, inicio, quantos, TODAS);
    }

    /** Lojas de uma chave "a,b,c" (várias lojas somadas), sem repetidas. */
    public static List<String> chavesDoGrupo(String chave) {
        return chave == null ? List.of() : java.util.Arrays.stream(chave.split(","))
                .map(String::strip).filter(c -> !c.isEmpty()).distinct().toList();
    }

    public Loja loja(String chave, String tipo, LocalDate inicio, int quantos, String plataforma) {
        List<String> grupo = chavesDoGrupo(chave);
        if (grupo.size() > 1) {
            return lojaGrupo(grupo, tipo, inicio, quantos, plataforma);
        }
        if (grupo.size() == 1) {
            chave = grupo.get(0);
        }
        String f = filtro(plataforma);
        Periodo p = periodo(tipo, inicio);
        List<Periodo> periodos = new ArrayList<>();
        Periodo x = p;
        for (int i = 0; i < Math.max(2, quantos); i++) {
            periodos.add(0, x);
            x = x.anterior();
        }
        Map<Periodo, Map<String, Metricas[]>> porPlat = calcularPorPlataforma(periodos, chave);
        Map<Periodo, Map<String, Metricas>> calc = escolher(porPlat, f);
        List<PontoSerie> serie = new ArrayList<>();
        Map<LocalDate, java.util.Set<String>> alteracoes = repo.alteracoesCardapio(chave, p.tipo(), periodos.get(0).inicio(), p.inicio());
        for (Periodo q : periodos) {
            Metricas[] mp = porPlat.get(q).get(chave);
            java.util.Set<String> alt = alteracoes.getOrDefault(q.inicio(), java.util.Set.of());
            serie.add(new PontoSerie(q, calc.get(q).get(chave), !alt.isEmpty(),
                    mp == null || mp[0] == null ? null : mp[0].faturamento(),
                    mp == null || mp[1] == null ? null : mp[1].faturamento(),
                    chave.startsWith("bi:") ? null : Pronto.de(prontos(List.of(chave), q, f).get(chave)),
                    alt.contains(IFOOD), alt.contains(FOOD99)));
        }
        Metricas[] atuais = porPlat.get(p).get(chave);
        Map<String, Metricas> porPlataforma = new LinkedHashMap<>();
        if (atuais != null && atuais[0] != null) {
            porPlataforma.put(IFOOD, atuais[0]);
        }
        if (atuais != null && atuais[1] != null) {
            porPlataforma.put(FOOD99, atuais[1]);
        }
        Metricas a = calc.get(p).get(chave);
        Metricas b = calc.get(p.anterior()) == null ? null : calc.get(p.anterior()).get(chave);
        String[] n = nomes().getOrDefault(chave, new String[]{chave, "IFOOD"});

        List<DiaLoja> dias = new ArrayList<>();
        List<IncidenteLoja> incs = new ArrayList<>();
        List<Map<String, Object>> curva = new ArrayList<>();
        Map<LocalDate, LinhaDia> diasIfood = new java.util.TreeMap<>();
        if (ehMerchant(chave)) {
            for (LinhaDia d : repo.dias(chave, p.inicio(), p.fim())) {
                diasIfood.put(d.dia(), d);
            }
        }
        Map<LocalDate, Fonte99.Dia99> dias99 = new java.util.TreeMap<>();
        if (fonte99 != null) {
            for (Fonte99.Dia99 d : fonte99.dias(p.inicio(), p.fim())) {
                if (d.chave().equals(chave)) {
                    dias99.put(d.dia(), d);
                }
            }
        }
        java.util.TreeSet<LocalDate> todosDias = new java.util.TreeSet<>(diasIfood.keySet());
        todosDias.addAll(dias99.keySet());
        for (LocalDate dia : todosDias) {
            LinhaDia di = f.equals(FOOD99) ? null : diasIfood.get(dia);
            Fonte99.Dia99 d9 = f.equals(IFOOD) ? null : dias99.get(dia);
            if (di == null && d9 == null) {
                continue;
            }
            int ped = (di == null ? 0 : di.pedidos()) + (d9 == null ? 0 : d9.pedidos());
            int canc = (di == null ? 0 : di.cancelados()) + (d9 == null ? 0 : d9.cancelados());
            BigDecimal fat = soma(di == null ? null : di.gmv(), d9 == null ? null : d9.itens());
            dias.add(new DiaLoja(dia, ped, canc, fat, di == null ? null : di.novosClientes(),
                    di == null ? null : di.tempoEntrega(), di == null ? null : di.gmv(), d9 == null ? null : d9.itens()));
        }
        if (ehMerchant(chave)) {
            Map<ChaveHora, BigDecimal> cv = repo.curvas().getOrDefault(chave, Map.of());
            OffsetDateTime agora = OffsetDateTime.now(clock);
            for (Intervalo i : unir(repo.incidentes(inicioDe(p), fimDe(p), agora))) {
                if (!i.merchantId().equals(chave)) {
                    continue;
                }
                Intervalo c = recortar(i, p);
                Estimativa e = Perdas.estimar(cv, c.inicio(), c.fim(), zona);
                incs.add(new IncidenteLoja(c.inicio(), c.fim(),
                        ChronoUnit.MINUTES.between(c.inicio(), c.fim()), e.valor()));
            }
            cv.forEach((k, v) -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("diaSemana", k.diaSemana());
                m.put("hora", k.hora());
                m.put("faturamentoMedio", v);
                curva.add(m);
            });
        }
        return new Loja(chave, n[0], n[1], p, a, b, variacao(a, b), serie, dias, incs, curva, recordes(serie), f,
                plataformas(porPlat, chave), porPlataforma);
    }

    /** Boletim de várias lojas juntas: cada número somado (ou recalculado sobre as somas), dia a dia e período a período. */
    Loja lojaGrupo(List<String> chaves, String tipo, LocalDate inicio, int quantos, String plataforma) {
        List<Loja> ls = new ArrayList<>();
        for (String c : chaves) {
            ls.add(loja(c, tipo, inicio, quantos, plataforma));
        }
        Loja l0 = ls.get(0);
        List<PontoSerie> serie = new ArrayList<>();
        for (int k = 0; k < l0.serie().size(); k++) {
            final int idx = k;
            List<PontoSerie> pts = ls.stream().map(l -> l.serie().get(idx)).toList();
            serie.add(new PontoSerie(pts.get(0).periodo(), somarLojas(pts.stream().map(PontoSerie::metricas).toList()),
                    pts.stream().anyMatch(PontoSerie::alteracaoCardapio),
                    pts.stream().map(PontoSerie::faturamentoIfood).reduce(null, PainelService::soma),
                    pts.stream().map(PontoSerie::faturamento99).reduce(null, PainelService::soma),
                    Pronto.somar(pts.stream().map(PontoSerie::pronto).toList()),
                    pts.stream().anyMatch(PontoSerie::alteracaoIfood), pts.stream().anyMatch(PontoSerie::alteracao99)));
        }
        Map<LocalDate, List<DiaLoja>> porDia = new java.util.TreeMap<>();
        ls.forEach(l -> l.dias().forEach(d -> porDia.computeIfAbsent(d.dia(), x -> new ArrayList<>()).add(d)));
        List<DiaLoja> dias = new ArrayList<>();
        porDia.forEach((dia, ds) -> {
            int ped = 0, canc = 0, peso = 0;
            Integer novos = null;
            BigDecimal tempo = BigDecimal.ZERO;
            for (DiaLoja d : ds) {
                ped += d.pedidos();
                canc += d.cancelados();
                novos = soma(novos, d.novosClientes());
                if (d.tempoEntrega() != null && d.pedidos() > 0) {
                    tempo = tempo.add(d.tempoEntrega().multiply(BigDecimal.valueOf(d.pedidos())));
                    peso += d.pedidos();
                }
            }
            dias.add(new DiaLoja(dia, ped, canc, ds.stream().map(DiaLoja::faturamento).reduce(null, PainelService::soma),
                    novos, peso == 0 ? null : tempo.divide(BigDecimal.valueOf(peso), 1, RoundingMode.HALF_UP),
                    ds.stream().map(DiaLoja::faturamentoIfood).reduce(null, PainelService::soma),
                    ds.stream().map(DiaLoja::faturamento99).reduce(null, PainelService::soma)));
        });
        List<IncidenteLoja> incs = new ArrayList<>();
        ls.forEach(l -> incs.addAll(l.incidentes()));
        incs.sort(Comparator.comparing(IncidenteLoja::inicio));
        // venda média por dia/hora: soma das lojas
        Map<String, Map<String, Object>> curva = new LinkedHashMap<>();
        for (Loja l : ls) {
            for (Map<String, Object> m : l.curva()) {
                String k = m.get("diaSemana") + "|" + m.get("hora");
                Map<String, Object> alvo = curva.computeIfAbsent(k, x -> {
                    Map<String, Object> n = new LinkedHashMap<>(m);
                    n.put("faturamentoMedio", BigDecimal.ZERO);
                    return n;
                });
                Object v = m.get("faturamentoMedio");
                if (v instanceof BigDecimal b) {
                    alvo.put("faturamentoMedio", ((BigDecimal) alvo.get("faturamentoMedio")).add(b));
                }
            }
        }
        Metricas a = somarLojas(ls.stream().map(Loja::atual).toList());
        Metricas b = somarLojas(ls.stream().map(Loja::anterior).toList());
        Map<String, Metricas> porPlataforma = new LinkedHashMap<>();
        for (String plat : List.of(IFOOD, FOOD99)) {
            Metricas m = somarLojas(ls.stream().map(l -> l.porPlataforma().get(plat)).toList());
            if (m != null) {
                porPlataforma.put(plat, m);
            }
        }
        java.util.LinkedHashSet<String> plats = new java.util.LinkedHashSet<>();
        ls.forEach(l -> plats.addAll(l.plataformas()));
        String nome = String.join(" + ", ls.stream().map(Loja::nome).toList());
        return new Loja(String.join(",", chaves), nome, l0.plataforma(), l0.periodo(), a, b, variacao(a, b), serie, dias,
                incs, new ArrayList<>(curva.values()), recordes(serie), l0.filtro(), new ArrayList<>(plats), porPlataforma);
    }

    private Map<String, Object> recordes(List<PontoSerie> serie) {
        Map<String, Object> r = new LinkedHashMap<>();
        BigDecimal soma = BigDecimal.ZERO, max = null;
        int n = 0, somaPed = 0, maxPed = 0;
        for (PontoSerie s : serie) {
            if (s.metricas() == null || s.metricas().faturamento() == null) {
                continue;
            }
            n++;
            soma = soma.add(s.metricas().faturamento());
            max = max == null || s.metricas().faturamento().compareTo(max) > 0 ? s.metricas().faturamento() : max;
            somaPed += nz(s.metricas().pedidos());
            maxPed = Math.max(maxPed, nz(s.metricas().pedidos()));
        }
        r.put("periodos", n);
        r.put("mediaFaturamento", n == 0 ? null : soma.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP));
        r.put("recordeFaturamento", max);
        r.put("mediaPedidos", n == 0 ? null : somaPed / n);
        r.put("recordePedidos", n == 0 ? null : maxPed);
        return r;
    }

    // ----------------------------------------------------------------- cálculo

    /** Métricas (todas as plataformas somadas) por período e loja. chaveUnica != null limita a uma loja. */
    Map<Periodo, Map<String, Metricas>> calcular(List<Periodo> periodos, String chaveUnica) {
        return escolher(calcularPorPlataforma(periodos, chaveUnica), TODAS);
    }

    /** Escolhe (ou soma) as plataformas conforme o filtro; lojas sem número na plataforma ficam de fora. */
    static Map<Periodo, Map<String, Metricas>> escolher(Map<Periodo, Map<String, Metricas[]>> porPlat, String filtro) {
        Map<Periodo, Map<String, Metricas>> out = new LinkedHashMap<>();
        porPlat.forEach((p, porLoja) -> {
            Map<String, Metricas> m = new LinkedHashMap<>();
            porLoja.forEach((c, arr) -> {
                Metricas x = switch (filtro) {
                    case IFOOD -> arr[0];
                    case FOOD99 -> arr[1];
                    default -> somarPlataformas(arr[0], arr[1]);
                };
                if (x != null) {
                    m.put(c, x);
                }
            });
            out.put(p, m);
        });
        return out;
    }

    /** Plataformas com número para a loja em algum dos períodos calculados. */
    static List<String> plataformas(Map<Periodo, Map<String, Metricas[]>> porPlat, String chave) {
        boolean ifood = false, n99 = false;
        for (Map<String, Metricas[]> porLoja : porPlat.values()) {
            Metricas[] a = porLoja.get(chave);
            if (a != null) {
                ifood |= a[0] != null;
                n99 |= a[1] != null;
            }
        }
        List<String> out = new ArrayList<>();
        if (ifood) {
            out.add(IFOOD);
        }
        if (n99) {
            out.add(FOOD99);
        }
        return out;
    }

    private static boolean ehMerchant(String chave) {
        return chave != null && !chave.startsWith("bi:") && !chave.startsWith("99:");
    }

    /** Métricas por período e loja, [0] = iFood e [1] = 99. chaveUnica != null limita a uma loja. */
    Map<Periodo, Map<String, Metricas[]>> calcularPorPlataforma(List<Periodo> periodos, String chaveUnica) {
        LocalDate de = periodos.stream().map(Periodo::inicio).min(LocalDate::compareTo).orElseThrow();
        LocalDate ate = periodos.stream().map(Periodo::fim).max(LocalDate::compareTo).orElseThrow();
        String tipo = periodos.get(0).tipo();
        LocalDate ontem = hoje().minusDays(1);

        String merchant = chaveUnica == null || !ehMerchant(chaveUnica) ? null : chaveUnica;
        List<LinhaDia> dias = chaveUnica != null && !ehMerchant(chaveUnica) ? List.of() : repo.dias(merchant, de, ate);
        Map<String, List<LinhaDia>> diasPorLoja = new HashMap<>();
        for (LinhaDia d : dias) {
            diasPorLoja.computeIfAbsent(d.merchantId(), k -> new ArrayList<>()).add(d);
        }
        // o BI tem linhas de cada plataforma para a mesma operação: iFood e 99 ficam separados
        Map<String, Map<LocalDate, PeriodoBi>> bi = new HashMap<>();
        Map<String, Map<LocalDate, PeriodoBi>> bi99 = new HashMap<>();
        for (PeriodoBi b : repo.periodosBi(tipo, de, ate)) {
            if (chaveUnica == null || chaveUnica.equals(b.chave())) {
                Map<String, Map<LocalDate, PeriodoBi>> alvo = FOOD99.equals(b.plataforma()) ? bi99
                        : IFOOD.equals(b.plataforma()) || b.plataforma() == null ? bi : null;
                if (alvo != null) {
                    alvo.computeIfAbsent(b.chave(), k -> new HashMap<>()).merge(b.inicio(), b, PainelService::somarBi);
                }
            }
        }
        Map<String, List<Fonte99.Dia99>> dias99 = new HashMap<>();
        Map<String, LocalDate> cobertura99 = fonte99 == null ? Map.of() : fonte99.coberturaDesde();
        if (fonte99 != null) {
            for (Fonte99.Dia99 d : fonte99.dias(de, ate)) {
                if (chaveUnica == null || chaveUnica.equals(d.chave())) {
                    dias99.computeIfAbsent(d.chave(), k -> new ArrayList<>()).add(d);
                }
            }
        }
        Map<String, Map<LocalDate, Manual>> manuais = new HashMap<>();
        for (Manual m : repo.manuais(tipo, de, ate)) {
            manuais.computeIfAbsent(m.chave(), k -> new HashMap<>()).put(m.inicio(), m);
        }
        Map<String, Map<LocalDate, PainelRepository.Manual99>> manuais99 = new HashMap<>();
        for (PainelRepository.Manual99 m : repo.manuais99(tipo, de, ate)) {
            manuais99.computeIfAbsent(m.chave(), k -> new HashMap<>()).put(m.inicio(), m);
        }
        Map<String, Map<ChaveHora, BigDecimal>> curvas = repo.curvas();
        OffsetDateTime agora = OffsetDateTime.now(clock);
        List<Intervalo> incidentes = unir(repo.incidentes(inicioDe(new Periodo(tipo, de, ate)),
                fimDe(new Periodo(tipo, de, ate)), agora));

        Set<String> chaves = new LinkedHashSet<>();
        if (chaveUnica != null) {
            chaves.add(chaveUnica);
        } else {
            chaves.addAll(repo.lojasAtivas());
            chaves.addAll(diasPorLoja.keySet());
            chaves.addAll(bi.keySet());
            chaves.addAll(bi99.keySet());
            chaves.addAll(dias99.keySet());
            chaves.addAll(cobertura99.keySet());
        }

        List<String> merchants = chaves.stream().filter(PainelService::ehMerchant).toList();
        Map<Periodo, Map<String, Metricas[]>> out = new LinkedHashMap<>();
        for (Periodo p : periodos) {
            Map<String, Metricas[]> porLoja = new LinkedHashMap<>();
            LocalDate fimEfetivo = p.fim().isAfter(ontem) ? ontem : p.fim();
            Map<String, FonteFinanceiro.Resumo> fin = Map.of();
            if (financeiro != null && !merchants.isEmpty() && !fimEfetivo.isBefore(p.inicio())) {
                try {
                    fin = financeiro.resumo(merchants, p.inicio(), fimEfetivo);
                } catch (RuntimeException e) {
                    fin = Map.of();   // sem o Financeiro, segue com o lançamento manual
                }
            }
            for (String c : chaves) {
                List<LinhaDia> ds = diasPorLoja.getOrDefault(c, List.of()).stream()
                        .filter(d -> !d.dia().isBefore(p.inicio()) && !d.dia().isAfter(p.fim())).toList();
                long esperado = fimEfetivo.isBefore(p.inicio()) ? 0
                        : ChronoUnit.DAYS.between(p.inicio(), fimEfetivo) + 1;
                PeriodoBi b = bi.getOrDefault(c, Map.of()).get(p.inicio());
                Manual m = comFinanceiro(manuais.getOrDefault(c, Map.of()).get(p.inicio()), fin.get(c), c, p);
                Metricas m99 = com99(metricas99(c, p, dias99, cobertura99, bi99),
                        manuais99.getOrDefault(c, Map.of()).get(p.inicio()));
                Estimativa perda = null;
                if (ehMerchant(c)) {
                    perda = Estimativa.ZERO;
                    for (Intervalo i : incidentes) {
                        if (i.merchantId().equals(c)) {
                            Intervalo r = recortar(i, p);
                            if (r.fim().isAfter(r.inicio())) {
                                perda = perda.somar(Perdas.estimar(curvas.get(c), r.inicio(), r.fim(), zona));
                            }
                        }
                    }
                }
                Metricas met;
                if (esperado > 0 && ds.size() >= esperado) {
                    met = deDias(ds, b, m, perda);
                } else if (b != null) {
                    met = deBi(b, m, perda);
                } else if (!ds.isEmpty()) {
                    met = deDias(ds, null, m, perda);   // período em andamento ou coleta parcial
                } else if (m != null) {
                    Portal pt = Portal.de(m, null);
                    met = new Metricas(null, null, null, null, null, null, null, pt.conversao(), pt.repasse(), null, null,
                            perda == null ? null : perda.minutos(), perda == null ? null : perda.valor(),
                            pt.conversaoManual(), pt.repasseManual(), pt.bruto(), pt.liquido(), pt.recebido(),
                            pt.repassado(), pt.taxa(), pt.custo());
                } else {
                    met = null;
                }
                if (met != null || m99 != null) {
                    porLoja.put(c, new Metricas[]{met, m99});
                }
            }
            out.put(p, porLoja);
        }
        return out;
    }

    /**
     * 99 no período: a API quando ela já cobria a loja no início do período; senão a linha da 99 no BI; e, sem BI,
     * o que a API tiver (período que começa antes da cobertura).
     */
    private static Metricas metricas99(String c, Periodo p, Map<String, List<Fonte99.Dia99>> dias99,
                                       Map<String, LocalDate> cobertura, Map<String, Map<LocalDate, PeriodoBi>> bi99) {
        LocalDate desde = cobertura.get(c);
        List<Fonte99.Dia99> ds = dias99.getOrDefault(c, List.of()).stream()
                .filter(d -> !d.dia().isBefore(p.inicio()) && !d.dia().isAfter(p.fim())).toList();
        PeriodoBi b = bi99.getOrDefault(c, Map.of()).get(p.inicio());
        if (desde != null && !p.inicio().isBefore(desde)) {
            // números da API; conversão e novos clientes (que a API não traz) do BI, quando lançados lá
            Metricas api = de99(ds);
            return b == null ? api : com99(api, new PainelRepository.Manual99(c, p.tipo(), p.inicio(), b.conversao(),
                    b.novosClientes(), null));
        }
        if (b != null) {
            return deBi(b, null, null);
        }
        return ds.isEmpty() ? null : de99(ds);
    }

    /** Conversão, novos clientes e tempo de entrega da 99 lançados à mão por cima dos números da API/BI. */
    static Metricas com99(Metricas m, PainelRepository.Manual99 x) {
        if (m == null || x == null) {
            return m;
        }
        return new Metricas(m.fonte(), m.pedidos(), m.faturamento(), m.ticket(), m.cancelamentos(), m.taxaCancelamento(),
                x.novosClientes() != null ? x.novosClientes() : m.novosClientes(),
                x.conversao() != null ? x.conversao() : m.conversao(), m.repasse(),
                x.tempoEntrega() != null ? x.tempoEntrega() : m.tempoEntrega(), m.incentivoLoja(),
                m.minutosFechada(), m.perdaEstimada(), x.conversao() != null || m.conversaoManual(), m.repasseManual(),
                m.valorBruto(), m.valorLiquido(), m.recebidoViaLoja(), m.repassadoPlataforma(), m.taxaRepasse(),
                m.custoPlataforma());
    }

    /**
     * Conversão de várias fontes juntas: visitas de cada uma = pedidos ÷ conversão; total = Σ pedidos ÷ Σ visitas.
     * Só quando todas as fontes com pedidos têm conversão.
     */
    static BigDecimal conversaoJunta(List<Metricas> ms) {
        BigDecimal ped = BigDecimal.ZERO, visitas = BigDecimal.ZERO;
        for (Metricas m : ms) {
            if (m == null || m.pedidos() == null || m.pedidos() == 0) {
                continue;
            }
            if (m.conversao() == null || m.conversao().signum() <= 0) {
                return null;
            }
            ped = ped.add(BigDecimal.valueOf(m.pedidos()));
            visitas = visitas.add(BigDecimal.valueOf(m.pedidos()).divide(m.conversao(), 6, RoundingMode.HALF_UP));
        }
        return visitas.signum() == 0 ? null : ped.divide(visitas, 4, RoundingMode.HALF_UP);
    }

    /**
     * Várias lojas somadas: pedidos, faturamento, cancelamentos, novos clientes e valores do Portal somados;
     * ticket, taxa de repasse e custo recalculados sobre as somas; tempo de entrega ponderado pelos pedidos.
     * Repasse só quando todas as lojas com faturamento têm repasse.
     */
    static Metricas somarLojas(List<Metricas> lista) {
        List<Metricas> ms = lista.stream().filter(java.util.Objects::nonNull).toList();
        if (ms.isEmpty()) {
            return null;
        }
        if (ms.size() == 1) {
            return ms.get(0);
        }
        Integer ped = null, canc = null, novos = null;
        Long min = null;
        BigDecimal fat = null, inc = null, perda = null, rep = BigDecimal.ZERO, bruto = BigDecimal.ZERO,
                liq = null, rec = null, repd = null, tempoSoma = BigDecimal.ZERO;
        boolean repasseEmTodas = true, brutoEmTodas = true, convManual = false, repManual = false;
        int tempoPeso = 0;
        java.util.Set<String> fontes = new java.util.HashSet<>();
        for (Metricas m : ms) {
            fontes.add(m.fonte());
            ped = soma(ped, m.pedidos());
            canc = soma(canc, m.cancelamentos());
            novos = soma(novos, m.novosClientes());
            fat = soma(fat, m.faturamento());
            inc = soma(inc, m.incentivoLoja());
            perda = soma(perda, m.perdaEstimada());
            if (m.minutosFechada() != null) {
                min = (min == null ? 0L : min) + m.minutosFechada();
            }
            boolean temFat = m.faturamento() != null && m.faturamento().signum() != 0;
            if (m.repasse() != null) {
                rep = rep.add(m.repasse());
            } else if (temFat) {
                repasseEmTodas = false;
            }
            if (m.valorBruto() != null) {
                bruto = bruto.add(m.valorBruto());
            } else if (temFat) {
                brutoEmTodas = false;
            }
            liq = soma(liq, m.valorLiquido());
            rec = soma(rec, m.recebidoViaLoja());
            repd = soma(repd, m.repassadoPlataforma());
            if (m.tempoEntrega() != null && m.pedidos() != null && m.pedidos() > 0) {
                tempoSoma = tempoSoma.add(m.tempoEntrega().multiply(BigDecimal.valueOf(m.pedidos())));
                tempoPeso += m.pedidos();
            }
            convManual |= m.conversaoManual();
            repManual |= m.repasseManual();
        }
        BigDecimal repasse = repasseEmTodas ? rep : null;
        BigDecimal brutoT = brutoEmTodas ? bruto : null;
        BigDecimal taxa = taxaRepasse(repasse, brutoT, repd);
        return new Metricas(fontes.size() == 1 ? fontes.iterator().next() : GRUPO, ped, fat,
                ped == null || ped == 0 || fat == null ? null : fat.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP),
                canc, ped == null || canc == null ? null : taxa(canc, ped + canc), novos, conversaoJunta(ms), repasse,
                tempoPeso == 0 ? null : tempoSoma.divide(BigDecimal.valueOf(tempoPeso), 1, RoundingMode.HALF_UP),
                inc, min, perda, convManual, repManual, brutoT, liq, rec, repd, taxa,
                taxa == null ? null : BigDecimal.ONE.subtract(taxa));
    }

    /** Números da 99 pela API: faturamento = valor dos itens; repasse = repasse da 99 + recebido direto. */
    static Metricas de99(List<Fonte99.Dia99> ds) {
        int ped = 0, canc = 0;
        BigDecimal itens = BigDecimal.ZERO, liq = BigDecimal.ZERO, rec = BigDecimal.ZERO;
        for (Fonte99.Dia99 d : ds) {
            ped += d.pedidos();
            canc += d.cancelados();
            itens = itens.add(nz(d.itens()));
            liq = liq.add(nz(d.liquido()));
            rec = rec.add(nz(d.recebido()));
        }
        BigDecimal repasse = liq.add(rec);
        BigDecimal taxa = taxaRepasse(repasse, itens, null);
        return new Metricas("API99", ped, itens, ped == 0 ? null : itens.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP),
                canc, taxa(canc, ped + canc), null, null, repasse, null, null, null, null, false, false, itens, liq, rec,
                null, taxa, taxa == null ? null : BigDecimal.ONE.subtract(taxa));
    }

    /**
     * iFood + 99: soma pedidos, faturamento, cancelamentos e valores do Portal; ticket, taxa de repasse e custo
     * recalculados sobre o total (só quando as duas têm repasse). Conversão, novos clientes, tempo de entrega e
     * perdas são só do iFood.
     */
    static Metricas somarPlataformas(Metricas i, Metricas n) {
        if (i == null || n == null) {
            return i == null ? n : i;
        }
        Integer ped = soma(i.pedidos(), n.pedidos());
        BigDecimal fat = soma(i.faturamento(), n.faturamento());
        Integer canc = soma(i.cancelamentos(), n.cancelamentos());
        boolean repasseNasDuas = i.repasse() != null && n.repasse() != null;
        BigDecimal repasse = repasseNasDuas ? i.repasse().add(n.repasse()) : null;
        BigDecimal bruto = i.valorBruto() != null && n.valorBruto() != null ? i.valorBruto().add(n.valorBruto()) : null;
        BigDecimal taxa = repasseNasDuas ? taxaRepasse(repasse, bruto, i.repassadoPlataforma()) : null;
        return new Metricas(TODAS, ped, fat,
                ped == null || ped == 0 || fat == null ? null : fat.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP),
                canc, ped == null || canc == null ? null : taxa(canc, ped + canc), soma(i.novosClientes(), n.novosClientes()),
                n.conversao() == null ? i.conversao() : conversaoJunta(List.of(i, n)), repasse,
                i.tempoEntrega(), i.incentivoLoja(), i.minutosFechada(), i.perdaEstimada(), i.conversaoManual(),
                i.repasseManual(), bruto, soma(i.valorLiquido(), n.valorLiquido()),
                soma(i.recebidoViaLoja(), n.recebidoViaLoja()), i.repassadoPlataforma(), taxa,
                taxa == null ? null : BigDecimal.ONE.subtract(taxa));
    }

    private static Metricas deDias(List<LinhaDia> ds, PeriodoBi b, Manual m, Estimativa perda) {
        int ped = 0, canc = 0, novos = 0;
        boolean temNovos = false;
        BigDecimal fat = BigDecimal.ZERO, inc = BigDecimal.ZERO, tempoSoma = BigDecimal.ZERO;
        int tempoPeso = 0;
        for (LinhaDia d : ds) {
            ped += d.pedidos();
            canc += d.cancelados();
            fat = fat.add(nz(d.gmv()));
            inc = inc.add(nz(d.incentivoLoja()));
            if (d.novosClientes() != null) {
                novos += d.novosClientes();
                temNovos = true;
            }
            if (d.tempoEntrega() != null && d.pedidos() > 0) {
                tempoSoma = tempoSoma.add(d.tempoEntrega().multiply(BigDecimal.valueOf(d.pedidos())));
                tempoPeso += d.pedidos();
            }
        }
        Portal pt = Portal.de(m, b);
        return new Metricas("ANALYTICS", ped, fat, ped == 0 ? null : fat.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP),
                canc, taxa(canc, ped + canc), temNovos ? novos : null, pt.conversao(), pt.repasse(),
                tempoPeso == 0 ? null : tempoSoma.divide(BigDecimal.valueOf(tempoPeso), 1, RoundingMode.HALF_UP),
                inc, perda == null ? null : perda.minutos(), perda == null ? null : perda.valor(),
                pt.conversaoManual(), pt.repasseManual(), pt.bruto(), pt.liquido(), pt.recebido(), pt.repassado(),
                pt.taxa(), pt.custo());
    }

    private static Metricas deBi(PeriodoBi b, Manual m, Estimativa perda) {
        Integer ped = b.pedidos();
        Integer canc = b.cancelamentos();
        Portal pt = Portal.de(m, b);
        BigDecimal ticket = b.ticket() != null ? b.ticket()
                : ped == null || ped == 0 || b.faturamento() == null ? null
                : b.faturamento().divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP);
        return new Metricas("BI", ped, b.faturamento(), ticket, canc,
                ped == null || canc == null ? null : taxa(canc, ped + canc), b.novosClientes(), pt.conversao(),
                pt.repasse(), b.tempoEntrega(), b.incentivosLoja(), perda == null ? null : perda.minutos(),
                perda == null ? null : perda.valor(), pt.conversaoManual(), pt.repasseManual(), pt.bruto(),
                pt.liquido(), pt.recebido(), pt.repassado(), pt.taxa(), pt.custo());
    }

    /** Duas operações do BI ligadas à mesma loja no mesmo período: soma. */
    private static PeriodoBi somarBi(PeriodoBi a, PeriodoBi b) {
        Integer ped = soma(a.pedidos(), b.pedidos());
        BigDecimal fat = soma(a.faturamento(), b.faturamento());
        return new PeriodoBi(a.chave(), a.plataforma(), a.periodoTipo(), a.inicio(), a.fim(), ped, fat,
                ped == null || ped == 0 || fat == null ? null : fat.divide(BigDecimal.valueOf(ped), 2, RoundingMode.HALF_UP),
                soma(a.repasse(), b.repasse()), a.conversao() != null ? a.conversao() : b.conversao(),
                soma(a.novosClientes(), b.novosClientes()), a.tempoEntrega() != null ? a.tempoEntrega() : b.tempoEntrega(),
                soma(a.cancelamentos(), b.cancelamentos()), a.tempoAberto(), soma(a.incentivosIfood(), b.incentivosIfood()),
                soma(a.incentivosLoja(), b.incentivosLoja()), soma(a.valorBruto(), b.valorBruto()),
                soma(a.valorLiquido(), b.valorLiquido()), soma(a.recebidoViaLoja(), b.recebidoViaLoja()),
                soma(a.repassadoPlataforma(), b.repassadoPlataforma()));
    }

    /** Diferença em pontos percentuais (0,25 → 0,20 = −5 p.p.). */
    private static BigDecimal pontos(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? null
                : a.subtract(b).multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Variação % (atual vs anterior) dos principais números. */
    static Map<String, BigDecimal> variacao(Metricas a, Metricas b) {
        Map<String, BigDecimal> v = new LinkedHashMap<>();
        if (a == null || b == null) {
            return v;
        }
        v.put("faturamento", pct(a.faturamento(), b.faturamento()));
        v.put("pedidos", pct(dec(a.pedidos()), dec(b.pedidos())));
        v.put("ticket", pct(a.ticket(), b.ticket()));
        v.put("cancelamentos", pct(dec(a.cancelamentos()), dec(b.cancelamentos())));
        v.put("taxaCancelamento", pontos(a.taxaCancelamento(), b.taxaCancelamento()));
        v.put("novosClientes", pct(dec(a.novosClientes()), dec(b.novosClientes())));
        v.put("conversao", pontos(a.conversao(), b.conversao()));
        v.put("repasse", pct(a.repasse(), b.repasse()));
        v.put("taxaRepasse", pontos(a.taxaRepasse(), b.taxaRepasse()));
        v.put("custoPlataforma", pontos(a.custoPlataforma(), b.custoPlataforma()));
        return v;
    }

    // ----------------------------------------------------------------- nomes

    /** chave -> {nome, plataforma}. */
    public record OpcaoLoja(String chave, String nome, String plataforma) {
    }

    /** Todas as lojas que podem aparecer no painel (para escolher nos acessos). */
    public List<OpcaoLoja> opcoesLojas() {
        List<OpcaoLoja> out = new ArrayList<>();
        nomes().forEach((k, v) -> out.add(new OpcaoLoja(k, v[0], v[1])));
        out.sort(Comparator.comparing((OpcaoLoja o) -> o.nome() == null ? "" : o.nome().toLowerCase()));
        return out;
    }

    Map<String, String[]> nomes() {
        Map<String, String[]> out = new HashMap<>();
        repo.nomesLojas().forEach((k, v) -> out.put(k, new String[]{v == null ? k : v, "IFOOD"}));
        for (PainelRepository.OperacaoBi op : repo.operacoesBi()) {
            String chave = op.merchantId() != null ? op.merchantId() : "bi:" + op.idOperacao();
            out.putIfAbsent(chave, new String[]{nomeOperacao(op.loja(), op.operacao()), op.plataforma()});
        }
        if (fonte99 != null) {
            fonte99.lojasSo99().forEach((k, v) -> out.putIfAbsent(k, new String[]{v == null ? k : v, FOOD99}));
        }
        return out;
    }

    /**
     * Nome de uma loja que só existe no BI: a operação sozinha costuma ser só o bairro ("Anápolis", "Asa Norte"),
     * então vai com a marca na frente, a não ser que a operação já traga a marca ("Pizzaria Na Brasa").
     */
    static String nomeOperacao(String loja, String operacao) {
        if (operacao == null || operacao.isBlank()) {
            return loja;
        }
        if (loja == null || loja.isBlank() || semAcento(operacao).contains(semAcento(loja))) {
            return operacao;
        }
        return loja + " - " + operacao;
    }

    private static String semAcento(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(java.util.Locale.ROOT).trim();
    }

    // ----------------------------------------------------------------- apoio

    private OffsetDateTime inicioDe(Periodo p) {
        return p.inicio().atStartOfDay(zona).toOffsetDateTime();
    }

    private OffsetDateTime fimDe(Periodo p) {
        return p.fim().plusDays(1).atStartOfDay(zona).toOffsetDateTime();
    }

    private Intervalo recortar(Intervalo i, Periodo p) {
        OffsetDateTime ini = i.inicio().isBefore(inicioDe(p)) ? inicioDe(p) : i.inicio();
        OffsetDateTime fim = i.fim().isAfter(fimDe(p)) ? fimDe(p) : i.fim();
        return new Intervalo(i.merchantId(), ini, fim.isBefore(ini) ? ini : fim);
    }

    /** Junta incidentes sobrepostos da mesma loja (várias operações/canais fechados ao mesmo tempo). */
    public static List<Intervalo> unir(List<Intervalo> lista) {
        List<Intervalo> ord = new ArrayList<>(lista);
        ord.sort(Comparator.comparing(Intervalo::merchantId).thenComparing(Intervalo::inicio));
        List<Intervalo> out = new ArrayList<>();
        for (Intervalo i : ord) {
            Intervalo u = out.isEmpty() ? null : out.get(out.size() - 1);
            if (u != null && u.merchantId().equals(i.merchantId()) && !i.inicio().isAfter(u.fim())) {
                out.set(out.size() - 1, new Intervalo(u.merchantId(), u.inicio(),
                        i.fim().isAfter(u.fim()) ? i.fim() : u.fim()));
            } else {
                out.add(i);
            }
        }
        return out;
    }

    static BigDecimal pct(BigDecimal a, BigDecimal b) {
        if (a == null || b == null || b.signum() == 0) {
            return null;
        }
        return a.subtract(b).multiply(BigDecimal.valueOf(100)).divide(b, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal taxa(int canc, int total) {
        return total == 0 ? null : BigDecimal.valueOf(canc).divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal dec(Integer i) {
        return i == null ? null : BigDecimal.valueOf(i);
    }

    private static int nz(Integer i) {
        return i == null ? 0 : i;
    }

    private static BigDecimal nz(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }

    static Integer soma(Integer a, Integer b) {
        // sem operador ternário: "b == null ? a : a + b" vira int e desembrulha null (NullPointerException)
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a + b;
    }

    private static BigDecimal soma(BigDecimal a, BigDecimal b) {
        return a == null ? b : b == null ? a : a.add(b);
    }
}
