package com.precificacao.precificacao.externo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Valor dos itens e taxa de entrega por loja e dia, tirados do relatório de pedidos do Portal (base histórica).
 * O Analytics só informa o frete já descontado das promoções de entrega (netDeliveryFee), então não dá para
 * separar itens e frete por ele quando a entrega foi grátis.
 */
public interface ItensDoRelatorio {

    /** Centavo de folga para comparar valores. */
    BigDecimal TOLERANCIA = new BigDecimal("0.01");

    /**
     * Um pedido que o relatório dá como valido (concluído ou cancelamento parcial).
     *
     * @param gmv     o que o Analytics soma no faturamento: itens que ficaram + taxa de entrega - desconto da loja
     * @param itens   valor dos itens integral (no cancelamento parcial, sem descontar o que foi cancelado)
     * @param taxa    taxa de entrega cheia
     * @param liquido o que o iFood repassou à loja por ele
     */
    record Pedido(BigDecimal gmv, BigDecimal itens, BigDecimal taxa, BigDecimal liquido) {
    }

    /**
     * @param itens                itens dos pedidos que valeram, integral (sem cancelados; cancelamento parcial não desconta)
     * @param taxaEntrega          taxa de entrega cheia desses pedidos
     * @param canceladosPagos      pedidos cancelados com reembolso à loja no motivo do Portal
     * @param itensCanceladosPagos valor dos itens desses pedidos
     * @param cancelados           pedidos que o relatório dá como cancelados
     * @param gmvCancelados        GMV desses cancelados (itens + taxa - desconto da loja)
     * @param pedidos              os pedidos válidos do dia, para conciliar com o Analytics
     */
    record Valores(BigDecimal itens, BigDecimal taxaEntrega, int canceladosPagos, BigDecimal itensCanceladosPagos,
                   int cancelados, BigDecimal gmvCancelados, List<Pedido> pedidos) {

        public Valores(BigDecimal itens, BigDecimal taxaEntrega, int canceladosPagos, BigDecimal itensCanceladosPagos) {
            this(itens, taxaEntrega, canceladosPagos, itensCanceladosPagos, 0, BigDecimal.ZERO, List.of());
        }
    }

    /** Chave: id curto da loja + "|" + dia (yyyy-MM-dd). Só os dias que já estão na base. */
    Map<String, Valores> buscar(Collection<String> idsLoja, LocalDate de, LocalDate ate);

    /**
     * Cancelado pago = o Portal diz que o iFood reembolsou a loja (coluna "motivo da impossibilidade de contestar"):
     * "o reembolso já foi aprovado para sua loja" ou "o iFood proativamente reembolsou sua loja".
     */
    static boolean reembolsoParaLoja(String motivo) {
        if (motivo == null) {
            return false;
        }
        String m = java.text.Normalizer.normalize(motivo, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
        return m.contains("reembolso ja foi aprovado para sua loja") || m.contains("proativamente reembolsou sua loja");
    }

    static String chave(String idLoja, LocalDate dia) {
        return idLoja + "|" + dia;
    }

    /**
     * Pedido concluído que o iFood cancelou depois (reembolsou o cliente) continua "CONCLUIDO" no relatório, mas o
     * Analytics já o conta como cancelado e o tira do faturamento. Aqui acha esse pedido (ou dois) pelo GMV que
     * sobra nos cancelados do Analytics e o tira dos itens e da taxa; como o relatório ainda não traz o motivo,
     * sem motivo de reembolso no relatório, não entra nos cancelados pagos. Sem diferença, ou sem um pedido que bata
     * com ela, devolve como está.
     */
    static Valores conciliar(Valores v, int canceladosApi, BigDecimal gmvCanceladoApi) {
        if (v == null || gmvCanceladoApi == null || canceladosApi <= v.cancelados() || v.pedidos().isEmpty()) {
            return v;
        }
        BigDecimal sobra = gmvCanceladoApi.subtract(v.gmvCancelados());
        if (sobra.compareTo(TOLERANCIA) < 0) {
            return v;
        }
        List<Pedido> achados = acharPorGmv(v.pedidos(), sobra, Math.min(2, canceladosApi - v.cancelados()));
        if (achados.isEmpty()) {
            return v;
        }
        BigDecimal itens = v.itens();
        BigDecimal taxa = v.taxaEntrega();
        for (Pedido p : achados) {
            itens = itens.subtract(p.itens());
            taxa = taxa.subtract(p.taxa());
        }
        List<Pedido> resto = new ArrayList<>(v.pedidos());
        achados.forEach(resto::remove);
        // sem o motivo do Portal (o relatório ainda dá o pedido como concluído), não conta como cancelado pago
        return new Valores(itens, taxa, v.canceladosPagos(), v.itensCanceladosPagos(), v.cancelados() + achados.size(),
                v.gmvCancelados().add(sobra), resto);
    }

    /** Um pedido com esse GMV ou, se não houver e couber, um par que some esse GMV. Vazio se não achar. */
    private static List<Pedido> acharPorGmv(List<Pedido> pedidos, BigDecimal alvo, int maximo) {
        for (Pedido p : pedidos) {
            if (perto(p.gmv(), alvo)) {
                return List.of(p);
            }
        }
        if (maximo >= 2) {
            for (int i = 0; i < pedidos.size(); i++) {
                for (int j = i + 1; j < pedidos.size(); j++) {
                    if (perto(pedidos.get(i).gmv().add(pedidos.get(j).gmv()), alvo)) {
                        return List.of(pedidos.get(i), pedidos.get(j));
                    }
                }
            }
        }
        return List.of();
    }

    private static boolean perto(BigDecimal a, BigDecimal b) {
        return a.subtract(b).abs().compareTo(TOLERANCIA) < 0;
    }
}
