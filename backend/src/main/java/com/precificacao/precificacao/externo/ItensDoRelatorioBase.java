package com.precificacao.precificacao.externo;

import com.precificacao.precificacao.painel.base.BaseHistoricaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lê da base histórica (public.pedidos, carregada com o relatório de pedidos do Portal). */
@Component
public class ItensDoRelatorioBase implements ItensDoRelatorio {

    private static final Logger log = LoggerFactory.getLogger(ItensDoRelatorioBase.class);

    private final BaseHistoricaService base;

    public ItensDoRelatorioBase(BaseHistoricaService base) {
        this.base = base;
    }

    /** Somas do dia enquanto lê os pedidos. */
    private static final class Soma {
        BigDecimal itens = BigDecimal.ZERO;
        BigDecimal taxa = BigDecimal.ZERO;
        int canceladosPagos;
        BigDecimal itensCanceladosPagos = BigDecimal.ZERO;
        int cancelados;
        BigDecimal gmvCancelados = BigDecimal.ZERO;
        final List<Pedido> pedidos = new ArrayList<>();
    }

    @Override
    public Map<String, Valores> buscar(Collection<String> idsLoja, LocalDate de, LocalDate ate) {
        Map<String, Valores> out = new HashMap<>();
        if (idsLoja.isEmpty() || !base.configurada()) {
            return out;
        }
        try {
            base.naBase(c -> {
                Map<String, Soma> somas = new HashMap<>();
                try (PreparedStatement ps = c.prepareStatement("""
                        SELECT p.id_loja::text, p.data_hora_pedido::date AS dia, p.status_final_pedido = 'CANCELADO' AS cancelado,
                               p.valor_itens - CASE WHEN p.status_final_pedido = 'CANCELAMENTO PARCIAL'
                                                    THEN coalesce(p.valor_itens_cancelados, 0) ELSE 0 END AS itens_validos,
                               p.valor_itens, coalesce(p.taxa_entrega_cliente, 0) AS taxa,
                               coalesce(p.incentivo_prom_loja, 0) AS desconto, p.valor_liquido,
                               p.motivo_impossibilidade_contestar
                        FROM public.pedidos p
                        WHERE p.id_loja::text = ANY (?)
                          AND p.data_hora_pedido >= ? AND p.data_hora_pedido < ?""")) {
                    ps.setArray(1, c.createArrayOf("text", idsLoja.toArray()));
                    ps.setTimestamp(2, Timestamp.valueOf(de.atStartOfDay()));
                    ps.setTimestamp(3, Timestamp.valueOf(ate.plusDays(1).atStartOfDay()));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Soma s = somas.computeIfAbsent(
                                    ItensDoRelatorio.chave(rs.getString(1), rs.getDate(2).toLocalDate()), k -> new Soma());
                            BigDecimal itensValidos = zero(rs.getBigDecimal(4));
                            BigDecimal itens = zero(rs.getBigDecimal(5));
                            BigDecimal taxa = zero(rs.getBigDecimal(6));
                            BigDecimal desconto = zero(rs.getBigDecimal(7));
                            BigDecimal liquido = rs.getBigDecimal(8);
                            if (rs.getBoolean(3)) {
                                s.cancelados++;
                                s.gmvCancelados = s.gmvCancelados.add(itens).add(taxa).subtract(desconto);
                                if (ItensDoRelatorio.reembolsoParaLoja(rs.getString(9))) {
                                    s.canceladosPagos++;
                                    s.itensCanceladosPagos = s.itensCanceladosPagos.add(itens);
                                }
                            } else {
                                // valor dos itens integral, como o Portal mostra (cancelamento parcial não desconta)
                                s.itens = s.itens.add(itens);
                                s.taxa = s.taxa.add(taxa);
                                s.pedidos.add(new Pedido(itensValidos.add(taxa).subtract(desconto), itens, taxa, liquido));
                            }
                        }
                    }
                }
                somas.forEach((k, s) -> out.put(k, new Valores(s.itens, s.taxa, s.canceladosPagos,
                        s.itensCanceladosPagos, s.cancelados, s.gmvCancelados, List.copyOf(s.pedidos))));
                return null;
            });
        } catch (RuntimeException e) {
            log.warn("Acesso externo: não consegui ler itens do relatório na base: {}", e.getMessage());
        }
        return out;
    }

    private static BigDecimal zero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
