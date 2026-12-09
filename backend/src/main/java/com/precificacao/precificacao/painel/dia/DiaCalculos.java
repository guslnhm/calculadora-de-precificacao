package com.precificacao.precificacao.painel.dia;

import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository.FechamentoDia;
import com.precificacao.precificacao.painel.PainelRepository.LinhaDia;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Contas da visão do dia (sem banco): números do dia de uma loja (ou de várias somadas), comparações com o mesmo
 * dia da semana, recordes e a frase-resumo.
 */
public final class DiaCalculos {

    private DiaCalculos() {
    }

    static final Locale PT = Locale.forLanguageTag("pt-BR");
    /** Ticket só conta em dia com pelo menos isso de pedidos (dia fraco distorce). */
    static final int MIN_PEDIDOS_TICKET = 15;
    /** Histórico mínimo para chamar de recorde. */
    static final int MIN_DIAS_HISTORICO = 60;
    static final int MIN_MESMO_DIA_SEMANA = 8;
    static final int MIN_DIAS_CARDAPIO = 14;
    /** Repasse e custo vêm só das vendas da API Sales, com histórico mais curto. */
    static final int MIN_DIAS_FINANCEIRO = 28;

    /** Números de um dia (painel = Analytics; fechamento = vendas da API Sales). */
    public record Numeros(LocalDate dia, Integer pedidos, BigDecimal faturamento, BigDecimal ticket, Integer cancelados,
                          Integer novosClientes, BigDecimal tempoEntrega, BigDecimal repasse, BigDecimal custo) {
    }

    public record Custo(BigDecimal bruto, BigDecimal descontoLoja, BigDecimal comissao, BigDecimal taxaPagamento,
                        BigDecimal outros, BigDecimal repasse, BigDecimal custo, int pedidos, int comValor) {
    }

    /** tipo: HISTORICO (toda a história), DIA_SEMANA (o maior naquele dia da semana), CARDAPIO (desde a alteração). */
    public record Recorde(String indicador, String tipo, BigDecimal valor, BigDecimal anterior, LocalDate dataAnterior,
                          LocalDate alteracao) {
    }

    /** Soma o painel de várias lojas por dia. */
    static Map<LocalDate, LinhaDia> somarPainel(Collection<LinhaDia> linhas) {
        Map<LocalDate, LinhaDia> out = new HashMap<>();
        for (LinhaDia l : linhas) {
            LinhaDia a = out.get(l.dia());
            if (a == null) {
                out.put(l.dia(), l);
                continue;
            }
            BigDecimal tempo = media(a.tempoEntrega(), a.pedidos(), l.tempoEntrega(), l.pedidos());
            out.put(l.dia(), new LinhaDia("*", l.dia(), a.pedidos() + l.pedidos(), a.cancelados() + l.cancelados(),
                    soma(a.gmv(), l.gmv()), soma(a.gmvCancelado(), l.gmvCancelado()),
                    a.novosClientes() == null && l.novosClientes() == null ? null
                            : nz(a.novosClientes()) + nz(l.novosClientes()),
                    soma(a.incentivoLoja(), l.incentivoLoja()), tempo, null, null));
        }
        return out;
    }

    static Map<LocalDate, FechamentoDia> somarFechamentos(Collection<FechamentoDia> fs) {
        Map<LocalDate, FechamentoDia> out = new HashMap<>();
        for (FechamentoDia f : fs) {
            FechamentoDia a = out.get(f.dia());
            out.put(f.dia(), a == null ? f : new FechamentoDia("*", f.dia(), a.pedidos() + f.pedidos(),
                    a.comValor() + f.comValor(), a.bruto().add(f.bruto()), a.descontoLoja().add(f.descontoLoja()),
                    a.comissao().add(f.comissao()), a.taxaPagamento().add(f.taxaPagamento()),
                    a.repasse().add(f.repasse())));
        }
        return out;
    }

    static Numeros numeros(LocalDate dia, LinhaDia p, FechamentoDia f) {
        Integer pedidos = p == null ? null : p.pedidos();
        BigDecimal fat = p == null ? null : p.gmv();
        BigDecimal ticket = p == null || p.pedidos() <= 0 || p.gmv() == null ? null
                : p.gmv().divide(BigDecimal.valueOf(p.pedidos()), 2, RoundingMode.HALF_UP);
        Custo c = custo(f);
        return new Numeros(dia, pedidos, fat, ticket, p == null ? null : p.cancelados(),
                p == null ? null : p.novosClientes(), p == null ? null : p.tempoEntrega(),
                c == null ? null : c.repasse(), c == null ? null : c.custo());
    }

    /** Detalhe do custo do dia; nulo sem vendas com valor. "Outros" fecha a conta (sob demanda, ajustes, offline). */
    static Custo custo(FechamentoDia f) {
        if (f == null || f.comValor() == 0 || f.bruto().signum() <= 0) {
            return null;
        }
        BigDecimal desc = f.descontoLoja().negate();
        BigDecimal com = f.comissao();
        BigDecimal pag = f.taxaPagamento();
        BigDecimal outros = f.repasse().subtract(f.bruto().add(desc).add(com).add(pag));
        BigDecimal custo = BigDecimal.ONE.subtract(f.repasse().divide(f.bruto(), 6, RoundingMode.HALF_UP))
                .setScale(4, RoundingMode.HALF_UP);
        return new Custo(f.bruto(), desc, com, pag, outros, f.repasse(), custo, f.pedidos(), f.comValor());
    }

    /** Variação de a sobre b (0,124 = +12,4%); nulo quando não dá para comparar. */
    static BigDecimal variacao(BigDecimal a, BigDecimal b) {
        if (a == null || b == null || b.signum() == 0) {
            return null;
        }
        return a.subtract(b).divide(b, 4, RoundingMode.HALF_UP);
    }

    static BigDecimal valor(String indicador, Numeros n) {
        return switch (indicador) {
            case "FATURAMENTO" -> n.faturamento();
            case "PEDIDOS" -> n.pedidos() == null ? null : BigDecimal.valueOf(n.pedidos());
            case "TICKET" -> n.pedidos() == null || n.pedidos() < MIN_PEDIDOS_TICKET ? null : n.ticket();
            case "REPASSE" -> n.repasse();
            case "MENOR_CUSTO" -> n.custo() == null ? null : n.custo().negate();
            default -> null;
        };
    }

    static final List<String> INDICADORES = List.of("FATURAMENTO", "PEDIDOS", "TICKET", "REPASSE", "MENOR_CUSTO");

    /**
     * Recordes do dia: para cada indicador, o mais forte entre histórico, mesmo dia da semana e desde a alteração
     * de cardápio. Só dias com venda contam; precisa de histórico mínimo em cada tipo.
     */
    static List<Recorde> recordes(Numeros hoje, List<Numeros> antes, LocalDate alteracao) {
        List<Recorde> out = new ArrayList<>();
        DayOfWeek dow = hoje.dia().getDayOfWeek();
        for (String ind : INDICADORES) {
            BigDecimal v = valor(ind, hoje);
            if (v == null) {
                continue;
            }
            boolean fin = ind.equals("REPASSE") || ind.equals("MENOR_CUSTO");
            List<Numeros> base = antes.stream().filter(n -> valor(ind, n) != null && n.pedidos() != null && n.pedidos() > 0)
                    .toList();
            Recorde r = recorde(ind, "HISTORICO", v, base, fin ? MIN_DIAS_FINANCEIRO : MIN_DIAS_HISTORICO, null);
            if (r == null) {
                r = recorde(ind, "DIA_SEMANA", v, base.stream().filter(n -> n.dia().getDayOfWeek() == dow).toList(),
                        fin ? 4 : MIN_MESMO_DIA_SEMANA, null);
            }
            if (r == null && alteracao != null) {
                r = recorde(ind, "CARDAPIO", v, base.stream().filter(n -> !n.dia().isBefore(alteracao)).toList(),
                        MIN_DIAS_CARDAPIO, alteracao);
            }
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }

    private static Recorde recorde(String ind, String tipo, BigDecimal v, List<Numeros> base, int min, LocalDate alt) {
        if (base.size() < min) {
            return null;
        }
        Numeros melhor = null;
        for (Numeros n : base) {
            if (melhor == null || valor(ind, n).compareTo(valor(ind, melhor)) >= 0) {
                melhor = n;
            }
        }
        BigDecimal max = valor(ind, melhor);
        if (v.compareTo(max) <= 0) {
            return null;
        }
        boolean negado = ind.equals("MENOR_CUSTO");
        return new Recorde(ind, tipo, negado ? v.negate() : v, negado ? max.negate() : max, melhor.dia(), alt);
    }

    static String diaSemana(LocalDate d) {
        String s = d.getDayOfWeek().getDisplayName(TextStyle.FULL, PT).replace("-feira", "");
        return s.substring(0, 1).toUpperCase(PT) + s.substring(1);
    }

    /** "Terça foi 12% melhor que a terça passada, puxada por mais pedidos. O custo do iFood ficou em 28,3%..." */
    static String resumo(Numeros hoje, Numeros semanaPassada, BigDecimal custoMes, int recordes) {
        StringBuilder sb = new StringBuilder();
        String nome = diaSemana(hoje.dia());
        boolean fem = hoje.dia().getDayOfWeek() != DayOfWeek.SATURDAY && hoje.dia().getDayOfWeek() != DayOfWeek.SUNDAY;
        BigDecimal vf = semanaPassada == null ? null : variacao(hoje.faturamento(), semanaPassada.faturamento());
        if (vf == null) {
            sb.append(nome).append(" fechou com ").append(fmtReais(hoje.faturamento())).append(" de faturamento.");
        } else {
            long pct = Math.round(Math.abs(vf.doubleValue()) * 100);
            String ref = (fem ? "a " : "o ") + nome.toLowerCase(PT) + (fem ? " passada" : " passado");
            if (pct == 0) {
                sb.append(nome).append(" ficou igual ").append(fem ? "à " : "ao ").append(ref.substring(2)).append('.');
            } else {
                sb.append(nome).append(" foi ").append(pct).append("% ").append(vf.signum() > 0 ? "melhor" : "pior")
                        .append(" que ").append(ref);
                BigDecimal vp = semanaPassada.pedidos() == null || hoje.pedidos() == null ? null
                        : variacao(BigDecimal.valueOf(hoje.pedidos()), BigDecimal.valueOf(semanaPassada.pedidos()));
                BigDecimal vt = variacao(hoje.ticket(), semanaPassada.ticket());
                if (vp != null && vt != null && vp.signum() == vf.signum() && vp.abs().compareTo(vt.abs()) >= 0) {
                    sb.append(", ").append(fem ? "puxada" : "puxado").append(" por ")
                            .append(vf.signum() > 0 ? "mais pedidos" : "menos pedidos");
                } else if (vt != null && vt.signum() == vf.signum()) {
                    sb.append(", ").append(fem ? "puxada" : "puxado").append(" pelo ticket ")
                            .append(vf.signum() > 0 ? "maior" : "menor");
                }
                sb.append('.');
            }
        }
        if (hoje.custo() != null) {
            sb.append(" O custo do iFood ficou em ").append(fmtPct(hoje.custo()));
            if (custoMes != null && hoje.custo().subtract(custoMes).abs().compareTo(new BigDecimal("0.005")) >= 0) {
                sb.append(hoje.custo().compareTo(custoMes) < 0 ? ", abaixo" : ", acima").append(" da média do mês");
            }
            sb.append('.');
        }
        if (recordes > 0) {
            sb.append(recordes == 1 ? " E veio 1 recorde!" : " E vieram " + recordes + " recordes!");
        }
        return sb.toString();
    }

    static String fmtPct(BigDecimal f) {
        return f.multiply(BigDecimal.valueOf(100)).setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + "%";
    }

    static String fmtReais(BigDecimal v) {
        if (v == null) {
            return "R$ 0";
        }
        return "R$ " + String.format(PT, "%,.0f", v);
    }

    static BigDecimal media(List<Numeros> ns, Function<Numeros, BigDecimal> f) {
        List<BigDecimal> vs = ns.stream().map(f).filter(java.util.Objects::nonNull).toList();
        if (vs.isEmpty()) {
            return null;
        }
        return vs.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(vs.size()), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal media(BigDecimal a, int pa, BigDecimal b, int pb) {
        if (a == null) {
            return b;
        }
        if (b == null || pa + pb == 0) {
            return a;
        }
        return a.multiply(BigDecimal.valueOf(pa)).add(b.multiply(BigDecimal.valueOf(pb)))
                .divide(BigDecimal.valueOf(pa + pb), 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal soma(BigDecimal a, BigDecimal b) {
        return a == null ? b : b == null ? a : a.add(b);
    }

    private static int nz(Integer i) {
        return i == null ? 0 : i;
    }
}
