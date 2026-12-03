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
     * @param gmv     o que o Analytics soma no faturamento: itens + taxa de entrega - desconto bancado pela loja
     * @param itens   itens (no cancelamento parcial, só o que ficou)
     * @param taxa    taxa de entrega cheia
     * @param liquido o que o iFood repassou à loja por ele
     */
    record Pedido(BigDecimal gmv, BigDecimal itens, BigDecimal taxa, BigDecimal liquido) {
    }

    /**
     * @param itens                itens dos pedidos que valeram (sem cancelados; cancelamento parcial só com o que ficou)
     * @param taxaEntrega          taxa de entrega cheia desses pedidos
     * @param canceladosPagos      pedidos cancelados que o iFood pagou à loja (líquido > 0)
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

    static String chave(String idLoja, LocalDate dia) {
        return idLoja + "|" + dia;
    }

    /**
     * Pedido concluído que o iFood cancelou depois (reembolsou o cliente) continua "CONCLUIDO" no relatório, mas o
     * Analytics já o conta como cancelado e o tira do faturamento. Aqui acha esse pedido (ou dois) pelo GMV que
     * sobra nos cancelados do Analytics e o tira dos itens e da taxa; se a loja recebeu por ele, entra nos
     * cancelados pagos. Sem diferença, ou sem um pedido que bata com ela, devolve como está.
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
        int pagos = v.canceladosPagos();
        BigDecimal itensPagos = v.itensCanceladosPagos();
        for (Pedido p : achados) {
            itens = itens.subtract(p.itens());
            taxa = taxa.subtract(p.taxa());
            if (p.liquido() != null && p.liquido().signum() > 0) {
                pagos++;
                itensPagos = itensPagos.add(p.itens());
            }
        }
        List<Pedido> resto = new ArrayList<>(v.pedidos());
        achados.forEach(resto::remove);
        return new Valores(itens, taxa, pagos, itensPagos, v.cancelados() + achados.size(),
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
