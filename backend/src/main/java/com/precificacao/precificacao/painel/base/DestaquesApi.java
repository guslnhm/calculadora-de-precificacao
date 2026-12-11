package com.precificacao.precificacao.painel.base;

import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository.VendaDia;
import com.precificacao.precificacao.painel.PainelRepository.LinhaDia;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Destaques do dia só com dados das APIs do iFood, sem relatório importado:
 * <ul>
 *   <li>custo do iFood por loja a partir das vendas da API Sales (módulo Financeiro), coletadas às 07:15;</li>
 *   <li>recordes de faturamento, pedidos e ticket médio a partir do histórico diário do painel (API Analytics).</li>
 * </ul>
 * Mesmas regras de antes (ver {@link Destaques}); a mensagem continua sendo montada por {@link Destaques#mensagem}.
 *
 * Por venda concluída: bruto = valor dos itens, mais a taxa de entrega quando a entrega não é do iFood (entrega
 * própria, sob demanda); repasse = saldo da venda no iFood, mais o que o cliente pagou direto à loja (pagamento na
 * entrega com a loja como responsável). Cancelada com saldo positivo (o iFood ainda paga) entra só no repasse.
 */
public final class DestaquesApi {

    private DestaquesApi() {
    }

    public static List<Destaques.Custo> custos(List<VendaDia> vendas, Map<String, String> nomes) {
        Map<String, Acumulado> porLoja = new LinkedHashMap<>();
        for (VendaDia v : vendas) {
            Acumulado a = porLoja.computeIfAbsent(v.merchantId(), k -> new Acumulado());
            BigDecimal saldo = v.saldo();
            if ("CANCELLED".equals(v.status())) {
                if (saldo != null && saldo.signum() > 0) {
                    a.repasse = a.repasse.add(saldo);
                }
                continue;
            }
            a.pedidos++;
            if (saldo == null || v.itens() == null) {
                continue;
            }
            a.comValor++;
            a.bruto = a.bruto.add(bruto(v));
            a.repasse = a.repasse.add(saldo).add(recebidoNaLoja(v));
        }
        List<Destaques.Custo> out = new ArrayList<>();
        porLoja.forEach((m, a) -> out.add(new Destaques.Custo(0, nomes.getOrDefault(m, m), a.pedidos, a.comValor,
                a.bruto, a.repasse)));
        return out;
    }

    static BigDecimal bruto(VendaDia v) {
        boolean entregaIfood = v.tipoEntrega() != null && v.tipoEntrega().startsWith("FULL_SERVICE");
        return v.itens().add(entregaIfood ? BigDecimal.ZERO : nz(v.taxaEntrega()));
    }

    /**
     * O que o cliente pagou direto à loja: pagamento com a loja responsável (na entrega, ou vale-refeição/benefício
     * que cai na maquininha/conta da loja mesmo pedido "ONLINE"); 0 quando o iFood recebe.
     */
    static BigDecimal recebidoNaLoja(VendaDia v) {
        String resp = v.responsavel() == null ? "" : v.responsavel();
        if (!resp.contains("MERCHANT") || resp.contains("IFOOD")) {
            return BigDecimal.ZERO;
        }
        BigDecimal pago = nz(v.itens()).add(nz(v.taxaEntrega())).add(nz(v.taxaServico()).abs())
                .subtract(nz(v.beneficioIfood())).subtract(nz(v.beneficioLoja())).subtract(nz(v.beneficioOutros()));
        return pago.max(BigDecimal.ZERO);
    }

    /**
     * Recordes do dia contra o histórico diário de cada loja: o histórico todo (pelo menos 60 dias com venda) e a
     * janela desde a última alteração de cardápio (sem alteração, os últimos 90 dias; pelo menos 14 dias).
     * Ticket só conta em dias com 15+ pedidos. Recorde na janela que também é histórico aparece só como histórico.
     */
    public static List<Destaques.Recorde> recordes(List<LinhaDia> linhas, LocalDate dia, Map<String, LocalDate> alteracoes,
                                                   Map<String, String> nomes) {
        Map<String, List<LinhaDia>> porLoja = new HashMap<>();
        for (LinhaDia l : linhas) {
            if (l.pedidos() > 0 && !l.dia().isAfter(dia)) {
                porLoja.computeIfAbsent(l.merchantId(), k -> new ArrayList<>()).add(l);
            }
        }
        List<Destaques.Recorde> out = new ArrayList<>();
        for (Map.Entry<String, List<LinhaDia>> e : porLoja.entrySet()) {
            String m = e.getKey();
            LinhaDia hoje = e.getValue().stream().filter(l -> l.dia().equals(dia)).findFirst().orElse(null);
            if (hoje == null) {
                continue;
            }
            List<LinhaDia> antes = e.getValue().stream().filter(l -> l.dia().isBefore(dia)).toList();
            LocalDate alt = alteracoes.get(m);
            LocalDate inicioJanela = alt != null ? alt : dia.minusDays(Destaques.DIAS_SEM_ALTERACAO);
            List<LinhaDia> janela = antes.stream().filter(l -> !l.dia().isBefore(inicioJanela)).toList();
            String nome = nomes.getOrDefault(m, m);
            for (String metrica : List.of("FATURAMENTO", "PEDIDOS", "TICKET")) {
                BigDecimal valor = valor(metrica, hoje);
                if (valor == null) {
                    continue;
                }
                Destaques.Recorde h = recorde(nome, metrica, valor, antes, true, alt, Destaques.MIN_DIAS_HISTORICO);
                if (h != null) {
                    out.add(h);
                    continue;
                }
                Destaques.Recorde j = recorde(nome, metrica, valor, janela, false, alt, Destaques.MIN_DIAS_JANELA);
                if (j != null) {
                    out.add(j);
                }
            }
        }
        out.sort(Comparator.comparing((Destaques.Recorde r) -> !r.historico()).thenComparing(Destaques.Recorde::loja)
                .thenComparing(r -> switch (r.metrica()) {
                    case "FATURAMENTO" -> 0;
                    case "PEDIDOS" -> 1;
                    default -> 2;
                }));
        return out;
    }

    private static Destaques.Recorde recorde(String loja, String metrica, BigDecimal valor, List<LinhaDia> base,
                                             boolean historico, LocalDate alt, int minDias) {
        List<LinhaDia> validos = base.stream().filter(l -> valor(metrica, l) != null).toList();
        if (validos.size() < minDias) {
            return null;
        }
        LinhaDia melhor = null;
        BigDecimal max = null;
        for (LinhaDia l : validos) {
            BigDecimal v = valor(metrica, l);
            if (max == null || v.compareTo(max) > 0 || (v.compareTo(max) == 0 && l.dia().isAfter(melhor.dia()))) {
                max = v;
                melhor = l;
            }
        }
        if (max == null || valor.compareTo(max) <= 0) {
            return null;
        }
        return new Destaques.Recorde(0, loja, metrica, valor, max, melhor.dia(), historico, alt);
    }

    static BigDecimal valor(String metrica, LinhaDia l) {
        return switch (metrica) {
            case "FATURAMENTO" -> l.gmv();
            case "PEDIDOS" -> BigDecimal.valueOf(l.pedidos());
            default -> l.gmv() == null || l.pedidos() < Destaques.MIN_PEDIDOS_TICKET ? null
                    : l.gmv().divide(BigDecimal.valueOf(l.pedidos()), 2, RoundingMode.HALF_UP);
        };
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static final class Acumulado {
        int pedidos;
        int comValor;
        BigDecimal bruto = BigDecimal.ZERO;
        BigDecimal repasse = BigDecimal.ZERO;
    }
}
