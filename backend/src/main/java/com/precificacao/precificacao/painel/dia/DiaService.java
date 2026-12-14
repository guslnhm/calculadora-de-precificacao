package com.precificacao.precificacao.painel.dia;

import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository;
import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository.FechamentoDia;
import com.precificacao.precificacao.painel.PainelRepository;
import com.precificacao.precificacao.painel.PainelRepository.Intervalo;
import com.precificacao.precificacao.painel.PainelRepository.LinhaDia;
import com.precificacao.precificacao.painel.PainelService;
import com.precificacao.precificacao.painel.dia.DiaCalculos.Custo;
import com.precificacao.precificacao.painel.dia.DiaCalculos.Numeros;
import com.precificacao.precificacao.painel.dia.DiaCalculos.Recorde;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Visão do dia: como foi ontem (ou um dia escolhido) numa loja e na carteira, só com dados das APIs do iFood
 * (painel diário do Analytics, vendas da API Sales, monitor de loja fechada). iFood por enquanto; a 99 vem depois.
 */
@Service
public class DiaService {

    static final int DIAS_HISTORICO = 730;
    /** Limites dos alertas da carteira. */
    static final BigDecimal QUEDA_FORTE = new BigDecimal("-0.15");
    static final BigDecimal CUSTO_ALTO = new BigDecimal("0.35");
    static final long MINUTOS_FECHADA = 30;
    static final BigDecimal CANCELAMENTO_ALTO = new BigDecimal("0.05");

    private final PainelRepository painel;
    private final FinanceiroIfoodRepository financeiro;
    private final Clock clock;
    private final ZoneId zona;

    public DiaService(PainelRepository painel, FinanceiroIfoodRepository financeiro, Clock clock, IfoodProperties ifood) {
        this.painel = painel;
        this.financeiro = financeiro;
        this.clock = clock;
        this.zona = ifood.zona();
    }

    /** Ontem no fuso das lojas. */
    public LocalDate ontem() {
        return LocalDate.now(clock.withZone(zona)).minusDays(1);
    }

    // ------------------------------------------------------------------ uma loja

    public Map<String, Object> loja(String chave, LocalDate dia) {
        List<String> ms = PainelService.chavesDoGrupo(chave);
        Map<String, String> nomes = painel.nomesLojas();
        LocalDate de = dia.minusDays(DIAS_HISTORICO);
        Map<LocalDate, LinhaDia> p = DiaCalculos.somarPainel(painel.diasDe(ms, de, dia));
        Map<LocalDate, FechamentoDia> f = DiaCalculos.somarFechamentos(financeiro.fechamentos(de, dia, ms));
        Map<LocalDate, Numeros> ns = new HashMap<>();
        for (LocalDate d : union(p.keySet(), f.keySet())) {
            ns.put(d, DiaCalculos.numeros(d, p.get(d), f.get(d)));
        }
        Numeros hoje = ns.getOrDefault(dia, DiaCalculos.numeros(dia, null, null));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chave", chave);
        out.put("nome", ms.stream().map(m -> nomes.getOrDefault(m, m)).collect(Collectors.joining(" + ")));
        out.put("dia", dia);
        out.put("ontem", ontem());
        out.put("disponivel", hoje.pedidos() != null && (hoje.pedidos() > 0 || nz(hoje.cancelados()) > 0));
        out.put("atual", hoje);
        out.put("aindaChegando", aindaChegando(p.get(dia), f.get(dia)));

        // comparações: sempre o mesmo dia da semana
        Numeros semana = ns.get(dia.minusDays(7));
        List<Numeros> quatro = new ArrayList<>();
        for (int k = 1; k <= 4; k++) {
            Numeros n = ns.get(dia.minusWeeks(k));
            if (n != null && n.pedidos() != null && n.pedidos() > 0) {
                quatro.add(n);
            }
        }
        List<Map<String, Object>> comps = new ArrayList<>();
        comps.add(comparacao("SEMANA", "Semana passada", dia.minusDays(7), semana, hoje));
        if (!quatro.isEmpty()) {
            Numeros media = new Numeros(null, null, DiaCalculos.media(quatro, Numeros::faturamento), null, null, null,
                    null, DiaCalculos.media(quatro, Numeros::repasse), null);
            Integer pedMedia = (int) Math.round(quatro.stream().mapToInt(n -> n.pedidos()).average().orElse(0));
            media = new Numeros(null, pedMedia, media.faturamento(),
                    pedMedia > 0 && media.faturamento() != null
                            ? media.faturamento().divide(BigDecimal.valueOf(pedMedia), 2, RoundingMode.HALF_UP) : null,
                    null, null, null, media.repasse(), null);
            comps.add(comparacao("MEDIA4", "Média das últimas " + quatro.size(), null, media, hoje));
        }
        comps.add(comparacao("MES", "Mês passado", dia.minusWeeks(4), ns.get(dia.minusWeeks(4)), hoje));
        comps.add(comparacao("ANO", "Ano passado", dia.minusWeeks(52), ns.get(dia.minusWeeks(52)), hoje));
        out.put("comparacoes", comps.stream().filter(c -> c.get("faturamento") != null).toList());

        // as últimas 8 vezes do mesmo dia da semana (mini-gráficos)
        List<Numeros> serie = new ArrayList<>();
        for (int k = 7; k >= 0; k--) {
            serie.add(ns.getOrDefault(dia.minusWeeks(k), DiaCalculos.numeros(dia.minusWeeks(k), null, null)));
        }
        out.put("serie", serie);

        // custo do dia e média do mês
        Custo custo = DiaCalculos.custo(f.get(dia));
        out.put("custo", custo);
        BigDecimal custoMes = custoPeriodo(f, dia.withDayOfMonth(1), dia);
        out.put("custoMes", custoMes);

        out.put("porHora", porHora(ms, dia));
        out.put("detalheCusto", detalheCusto(ms, dia));
        Map<String, Long> fechada = minutosFechada(dia);
        out.put("minutosFechada", ms.stream().mapToLong(m -> fechada.getOrDefault(m, 0L)).sum());
        out.put("mes", mes(p, dia));

        List<Numeros> antes = ns.values().stream().filter(n -> n.dia().isBefore(dia)).toList();
        LocalDate alteracao = ms.size() == 1 ? painel.ultimasAlteracoesCardapio(dia).get(ms.get(0)) : null;
        List<Recorde> recs = Boolean.TRUE.equals(out.get("disponivel"))
                ? DiaCalculos.recordes(hoje, antes, alteracao) : List.of();
        out.put("recordes", recs);
        out.put("resumo", Boolean.TRUE.equals(out.get("disponivel"))
                ? DiaCalculos.resumo(hoje, semana, custoMes, recs.size()) : null);
        out.put("vendasAte", financeiro.vendasConcluidas(dia) > 0);
        return out;
    }

    private Map<String, Object> comparacao(String id, String rotulo, LocalDate data, Numeros n, Numeros hoje) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", id);
        c.put("rotulo", rotulo);
        c.put("data", data);
        c.put("faturamento", n == null || n.pedidos() == null || n.pedidos() == 0 ? null : n.faturamento());
        c.put("pedidos", n == null ? null : n.pedidos());
        c.put("ticket", n == null ? null : n.ticket());
        c.put("repasse", n == null ? null : n.repasse());
        c.put("varFaturamento", n == null ? null : DiaCalculos.variacao(hoje.faturamento(), n.faturamento()));
        c.put("varPedidos", n == null || n.pedidos() == null || hoje.pedidos() == null ? null
                : DiaCalculos.variacao(BigDecimal.valueOf(hoje.pedidos()), BigDecimal.valueOf(n.pedidos())));
        c.put("varTicket", n == null ? null : DiaCalculos.variacao(hoje.ticket(), n.ticket()));
        c.put("varRepasse", n == null ? null : DiaCalculos.variacao(hoje.repasse(), n.repasse()));
        return c;
    }

    private static BigDecimal custoPeriodo(Map<LocalDate, FechamentoDia> f, LocalDate de, LocalDate ate) {
        BigDecimal bruto = BigDecimal.ZERO, repasse = BigDecimal.ZERO;
        for (FechamentoDia x : f.values()) {
            if (!x.dia().isBefore(de) && !x.dia().isAfter(ate) && x.comValor() > 0) {
                bruto = bruto.add(x.bruto());
                repasse = repasse.add(x.repasse());
            }
        }
        return bruto.signum() <= 0 ? null
                : BigDecimal.ONE.subtract(repasse.divide(bruto, 6, RoundingMode.HALF_UP)).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * A conta do custo aberta: pedido a pedido e o que passou pelo pedido mas não é custo da loja (cupom do iFood,
     * entrega e serviço pagos ao iFood), além do que o cliente pagou direto à loja.
     */
    Map<String, Object> detalheCusto(List<String> ms, LocalDate dia) {
        List<FinanceiroIfoodRepository.VendaDetalhe> vs = financeiro.vendasDetalhe(ms, dia);
        List<Map<String, Object>> pedidos = new ArrayList<>();
        BigDecimal descIfood = BigDecimal.ZERO, entregaIfood = BigDecimal.ZERO, servico = BigDecimal.ZERO;
        BigDecimal recebido = BigDecimal.ZERO, canceladosPagos = BigDecimal.ZERO, entregaPropria = BigDecimal.ZERO;
        int nRecebido = 0, nCancPagos = 0;
        for (FinanceiroIfoodRepository.VendaDetalhe v : vs) {
            boolean cancelada = "CANCELLED".equals(v.status());
            boolean comValor = v.itens() != null && v.saldo() != null;
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("pedido", v.pedido());
            p.put("hora", v.hora() == null ? null : v.hora().atZoneSameInstant(zona).toLocalTime().withSecond(0).withNano(0).toString());
            p.put("cancelado", cancelada);
            p.put("comValor", comValor);
            p.put("entregaIfood", v.entregaIfood());
            p.put("pagamento", v.pagamento());
            p.put("pagoNaLoja", v.recebido() != null && v.recebido().signum() > 0);
            if (comValor && !cancelada) {
                BigDecimal bruto = v.itens().add(v.entregaIfood() ? BigDecimal.ZERO : nzb(v.taxaEntrega()));
                BigDecimal desc = nzb(v.descontoLoja()).negate();
                BigDecimal com = nzb(v.comissao());
                BigDecimal pag = nzb(v.taxaPagamento());
                BigDecimal ajustes = v.repasse().subtract(bruto.add(desc).add(com).add(pag));
                p.put("itens", v.itens());
                p.put("entregaPropria", v.entregaIfood() ? null : nzb(v.taxaEntrega()));
                p.put("descontoLoja", desc);
                p.put("comissao", com);
                // percentual como o iFood cobrou (sobre a base dele: itens − cupom da loja no item)
                p.put("comissaoPct", v.comissaoPct() == null ? null : v.comissaoPct().movePointLeft(2));
                p.put("comissaoBase", v.comissaoBase());
                p.put("taxaPagamentoPct", v.taxaPagamentoPct() == null ? null : v.taxaPagamentoPct().movePointLeft(2));
                p.put("taxaPagamentoBase", v.taxaPagamentoBase());
                p.put("taxaPagamento", pag);
                p.put("ajustes", ajustes);
                p.put("repasse", v.repasse());
                p.put("custo", bruto.signum() <= 0 ? null
                        : BigDecimal.ONE.subtract(v.repasse().divide(bruto, 6, java.math.RoundingMode.HALF_UP))
                                .setScale(4, java.math.RoundingMode.HALF_UP));
                descIfood = descIfood.add(nzb(v.descontoIfood())).add(nzb(v.descontoOutros()));
                if (v.entregaIfood()) {
                    entregaIfood = entregaIfood.add(nzb(v.taxaEntrega()));
                } else {
                    entregaPropria = entregaPropria.add(nzb(v.taxaEntrega()));
                }
                servico = servico.add(nzb(v.taxaServico()).abs());
                if (v.recebido().signum() > 0) {
                    recebido = recebido.add(v.recebido());
                    nRecebido++;
                }
            } else if (cancelada && v.repasse() != null && v.repasse().signum() > 0) {
                p.put("repasse", v.repasse());
                canceladosPagos = canceladosPagos.add(v.repasse());
                nCancPagos++;
            }
            pedidos.add(p);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pedidos", pedidos);
        out.put("descontoIfood", descIfood);
        out.put("entregaIfood", entregaIfood);
        out.put("entregaPropria", entregaPropria);
        out.put("taxaServico", servico);
        out.put("recebidoNaLoja", recebido);
        out.put("pedidosPagosNaLoja", nRecebido);
        out.put("canceladosPagos", canceladosPagos);
        out.put("pedidosCanceladosPagos", nCancPagos);
        return out;
    }

    private List<Map<String, Object>> porHora(List<String> ms, LocalDate dia) {
        Map<Integer, Integer> h = financeiro.pedidosPorHora(ms, dia, zona.getId());
        Map<Integer, Integer> s = financeiro.pedidosPorHora(ms, dia.minusDays(7), zona.getId());
        if (h.isEmpty() && s.isEmpty()) {
            return List.of();
        }
        int ini = Math.min(h.keySet().stream().min(Integer::compare).orElse(24), s.keySet().stream().min(Integer::compare).orElse(24));
        int fim = Math.max(h.keySet().stream().max(Integer::compare).orElse(0), s.keySet().stream().max(Integer::compare).orElse(0));
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = ini; i <= fim; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("hora", i);
            m.put("pedidos", h.getOrDefault(i, 0));
            m.put("semanaPassada", s.getOrDefault(i, 0));
            out.add(m);
        }
        return out;
    }

    private Map<String, Long> minutosFechadaCache;
    private LocalDate minutosFechadaDia;

    /** Minutos de loja fechada no horário de funcionamento, por loja, no dia. */
    private synchronized Map<String, Long> minutosFechada(LocalDate dia) {
        if (dia.equals(minutosFechadaDia) && minutosFechadaCache != null) {
            return minutosFechadaCache;
        }
        OffsetDateTime de = dia.atStartOfDay(zona).toOffsetDateTime();
        OffsetDateTime ate = dia.plusDays(1).atStartOfDay(zona).toOffsetDateTime();
        Map<String, Long> out = new HashMap<>();
        for (Intervalo i : PainelService.unir(painel.incidentes(de, ate, OffsetDateTime.now(clock)))) {
            OffsetDateTime a = i.inicio().isBefore(de) ? de : i.inicio();
            OffsetDateTime b = i.fim().isAfter(ate) ? ate : i.fim();
            if (b.isAfter(a)) {
                out.merge(i.merchantId(), Duration.between(a, b).toMinutes(), Long::sum);
            }
        }
        minutosFechadaDia = dia;
        minutosFechadaCache = out;
        return out;
    }

    /** Mês até o dia contra o mesmo trecho do mês anterior, e a projeção pelo ritmo do mês. */
    private static Map<String, Object> mes(Map<LocalDate, LinhaDia> p, LocalDate dia) {
        LocalDate ini = dia.withDayOfMonth(1);
        LocalDate iniAnt = ini.minusMonths(1);
        LocalDate fimAnt = iniAnt.plusDays(Math.min(dia.getDayOfMonth(), iniAnt.lengthOfMonth()) - 1L);
        BigDecimal atual = somaGmv(p, ini, dia), anterior = somaGmv(p, iniAnt, fimAnt);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("acumulado", atual);
        m.put("anterior", anterior.signum() == 0 ? null : anterior);
        m.put("variacao", DiaCalculos.variacao(atual, anterior));
        m.put("dias", dia.getDayOfMonth());
        m.put("diasNoMes", dia.lengthOfMonth());
        m.put("projecao", atual.multiply(BigDecimal.valueOf(dia.lengthOfMonth()))
                .divide(BigDecimal.valueOf(dia.getDayOfMonth()), 0, RoundingMode.HALF_UP));
        return m;
    }

    private static BigDecimal somaGmv(Map<LocalDate, LinhaDia> p, LocalDate de, LocalDate ate) {
        BigDecimal t = BigDecimal.ZERO;
        for (LinhaDia l : p.values()) {
            if (!l.dia().isBefore(de) && !l.dia().isAfter(ate) && l.gmv() != null) {
                t = t.add(l.gmv());
            }
        }
        return t;
    }

    // ------------------------------------------------------------------ carteira

    /** Todas as lojas (ou as do mentorado) no dia, com alertas e recordes. */
    /**
     * O iFood libera os números do dia (Analytics) aos poucos, às vezes só à tarde ou no dia seguinte: se a API de
     * vendas já tem mais pedidos concluídos do que o Analytics, o dia ainda está chegando.
     */
    static boolean aindaChegando(LinhaDia painelDia, FechamentoDia vendas) {
        int analytics = painelDia == null ? 0 : painelDia.pedidos();
        return vendas != null && vendas.pedidos() > analytics;
    }

    public Map<String, Object> carteira(LocalDate dia, Set<String> permitidas) {
        Map<String, String> nomes = painel.nomesLojas();
        List<String> lojas = painel.lojasAtivas().stream()
                .filter(m -> permitidas == null || permitidas.contains(m)).toList();
        LocalDate de = dia.minusDays(DIAS_HISTORICO);
        Map<String, List<LinhaDia>> pPorLoja = painel.diasDe(lojas, de, dia).stream()
                .collect(Collectors.groupingBy(LinhaDia::merchantId));
        Map<String, List<FechamentoDia>> fPorLoja = financeiro.fechamentos(de, dia, lojas).stream()
                .collect(Collectors.groupingBy(FechamentoDia::merchantId));
        Map<String, LocalDate> alts = painel.ultimasAlteracoesCardapio(dia);
        Map<String, Long> fechada = minutosFechada(dia);

        List<Map<String, Object>> linhas = new ArrayList<>();
        BigDecimal fatTotal = BigDecimal.ZERO, fatSemana = BigDecimal.ZERO, brutoT = BigDecimal.ZERO, repT = BigDecimal.ZERO;
        int pedT = 0, pedSemana = 0, cresceram = 0, cairam = 0, comRecorde = 0;
        Map<String, Integer> recPorInd = new LinkedHashMap<>();
        List<String> lojasChegando = new ArrayList<>();
        for (String m : lojas) {
            Map<LocalDate, LinhaDia> p = DiaCalculos.somarPainel(pPorLoja.getOrDefault(m, List.of()));
            Map<LocalDate, FechamentoDia> f = DiaCalculos.somarFechamentos(fPorLoja.getOrDefault(m, List.of()));
            LinhaDia lh = p.get(dia);
            boolean chegando = aindaChegando(lh, f.get(dia));
            if (chegando) {
                lojasChegando.add(nomes.getOrDefault(m, m));
            }
            if (lh == null || lh.pedidos() <= 0) {
                continue;
            }
            Map<LocalDate, Numeros> ns = new HashMap<>();
            for (LocalDate d : union(p.keySet(), f.keySet())) {
                ns.put(d, DiaCalculos.numeros(d, p.get(d), f.get(d)));
            }
            Numeros hoje = ns.get(dia);
            Numeros sem = ns.get(dia.minusDays(7));
            BigDecimal var = sem == null ? null : DiaCalculos.variacao(hoje.faturamento(), sem.faturamento());
            List<Recorde> recs = DiaCalculos.recordes(hoje,
                    ns.values().stream().filter(n -> n.dia().isBefore(dia)).toList(), alts.get(m));
            long min = fechada.getOrDefault(m, 0L);
            BigDecimal taxaCanc = hoje.pedidos() + nz(hoje.cancelados()) == 0 ? null
                    : BigDecimal.valueOf(nz(hoje.cancelados()))
                    .divide(BigDecimal.valueOf(hoje.pedidos() + nz(hoje.cancelados())), 4, RoundingMode.HALF_UP);
            List<String> alertas = new ArrayList<>();
            if (var != null && var.compareTo(QUEDA_FORTE) <= 0) {
                alertas.add("QUEDA");
            }
            if (hoje.custo() != null && hoje.custo().compareTo(CUSTO_ALTO) > 0) {
                alertas.add("CUSTO");
            }
            if (min >= MINUTOS_FECHADA) {
                alertas.add("FECHADA");
            }
            if (taxaCanc != null && taxaCanc.compareTo(CANCELAMENTO_ALTO) > 0 && nz(hoje.cancelados()) >= 3) {
                alertas.add("CANCELAMENTOS");
            }
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("chave", m);
            l.put("nome", nomes.getOrDefault(m, m));
            l.put("faturamento", hoje.faturamento());
            l.put("varFaturamento", var);
            l.put("pedidos", hoje.pedidos());
            l.put("ticket", hoje.ticket());
            l.put("custo", hoje.custo());
            l.put("repasse", hoje.repasse());
            l.put("cancelados", hoje.cancelados());
            l.put("taxaCancelamento", taxaCanc);
            l.put("minutosFechada", min);
            l.put("aindaChegando", chegando);
            l.put("alertas", alertas);
            l.put("recordes", recs);
            linhas.add(l);

            fatTotal = fatTotal.add(nzb(hoje.faturamento()));
            pedT += hoje.pedidos();
            if (sem != null && sem.pedidos() != null) {
                fatSemana = fatSemana.add(nzb(sem.faturamento()));
                pedSemana += sem.pedidos();
            }
            FechamentoDia fh = f.get(dia);
            if (fh != null && fh.comValor() > 0) {
                brutoT = brutoT.add(fh.bruto());
                repT = repT.add(fh.repasse());
            }
            if (var != null) {
                if (var.signum() > 0) {
                    cresceram++;
                } else if (var.signum() < 0) {
                    cairam++;
                }
            }
            if (!recs.isEmpty()) {
                comRecorde++;
                for (Recorde r : recs) {
                    recPorInd.merge(r.indicador(), 1, Integer::sum);
                }
            }
        }
        linhas.sort(Comparator.comparing((Map<String, Object> l) -> (BigDecimal) l.get("varFaturamento"),
                Comparator.nullsLast(Comparator.naturalOrder())));
        Map<String, Object> tot = new LinkedHashMap<>();
        tot.put("faturamento", fatTotal);
        tot.put("varFaturamento", DiaCalculos.variacao(fatTotal, fatSemana));
        tot.put("pedidos", pedT);
        tot.put("varPedidos", pedSemana == 0 ? null
                : DiaCalculos.variacao(BigDecimal.valueOf(pedT), BigDecimal.valueOf(pedSemana)));
        tot.put("custo", brutoT.signum() <= 0 ? null
                : BigDecimal.ONE.subtract(repT.divide(brutoT, 6, RoundingMode.HALF_UP)).setScale(4, RoundingMode.HALF_UP));
        tot.put("lojas", linhas.size());
        tot.put("cresceram", cresceram);
        tot.put("cairam", cairam);
        tot.put("custoAlto", linhas.stream().filter(l -> ((List<?>) l.get("alertas")).contains("CUSTO")).count());
        tot.put("lojasComRecorde", comRecorde);
        tot.put("recordes", recPorInd.values().stream().mapToInt(Integer::intValue).sum());
        tot.put("recordesPorIndicador", recPorInd);
        tot.put("lojasChegando", lojasChegando);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dia", dia);
        out.put("ontem", ontem());
        out.put("totais", tot);
        out.put("linhas", linhas);
        return out;
    }

    private static Set<LocalDate> union(Collection<LocalDate> a, Collection<LocalDate> b) {
        Set<LocalDate> s = new java.util.HashSet<>(a);
        s.addAll(b);
        return s;
    }

    private static int nz(Integer i) {
        return i == null ? 0 : i;
    }

    private static BigDecimal nzb(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }
}
