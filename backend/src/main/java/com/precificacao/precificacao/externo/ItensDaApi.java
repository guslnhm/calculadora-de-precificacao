package com.precificacao.precificacao.externo;

import com.precificacao.precificacao.externo.ItensDoRelatorio.Pedido;
import com.precificacao.precificacao.externo.ItensDoRelatorio.Valores;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Os mesmos valores do relatório de pedidos (itens, taxa de entrega, cancelados pagos), tirados das vendas da
 * API Financeira do iFood (ifood_fin_venda, coletada todo dia). Assim o acesso de fora não depende mais de alguém
 * subir o relatório. Chave: merchant_id + "|" + dia.
 */
@Component
public class ItensDaApi {

    private static final Logger log = LoggerFactory.getLogger(ItensDaApi.class);

    private final JdbcTemplate jdbc;

    public ItensDaApi(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final class Soma {
        BigDecimal itens = BigDecimal.ZERO;
        BigDecimal taxa = BigDecimal.ZERO;
        int canceladosPagos;
        BigDecimal itensCanceladosPagos = BigDecimal.ZERO;
        int cancelados;
        BigDecimal gmvCancelados = BigDecimal.ZERO;
        final List<Pedido> pedidos = new ArrayList<>();
        boolean incompleta;
    }

    public Map<String, Valores> buscar(Collection<String> merchants, LocalDate de, LocalDate ate) {
        Map<String, Valores> out = new HashMap<>();
        if (merchants.isEmpty()) {
            return out;
        }
        List<Object> args = new ArrayList<>(List.of(Date.valueOf(de), Date.valueOf(ate)));
        args.addAll(merchants);
        Map<String, Soma> somas = new HashMap<>();
        try {
            jdbc.query("""
                    SELECT merchant_id, dia, status = 'CANCELLED' AS cancelado, COALESCE(itens, 0), COALESCE(taxa_entrega, 0),
                           COALESCE(beneficio_loja, 0), saldo, itens IS NULL AS sem_valores
                    FROM ifood_fin_venda
                    WHERE dia BETWEEN ? AND ? AND merchant_id IN (%s)"""
                    .formatted(String.join(",", Collections.nCopies(merchants.size(), "?"))), rs -> {
                Soma s = somas.computeIfAbsent(ItensDoRelatorio.chave(rs.getString(1), rs.getDate(2).toLocalDate()),
                        k -> new Soma());
                BigDecimal itens = rs.getBigDecimal(4);
                BigDecimal taxa = rs.getBigDecimal(5);
                BigDecimal desconto = rs.getBigDecimal(6).abs();
                BigDecimal saldo = rs.getBigDecimal(7);
                if (rs.getBoolean(8) && !rs.getBoolean(3)) {
                    s.incompleta = true;
                }
                if (rs.getBoolean(3)) {
                    s.cancelados++;
                    s.gmvCancelados = s.gmvCancelados.add(itens).add(taxa).subtract(desconto);
                    // cancelado com saldo positivo: o iFood pagou a loja por ele
                    if (saldo != null && saldo.signum() > 0) {
                        s.canceladosPagos++;
                        s.itensCanceladosPagos = s.itensCanceladosPagos.add(itens);
                    }
                } else {
                    s.itens = s.itens.add(itens);
                    s.taxa = s.taxa.add(taxa);
                    s.pedidos.add(new Pedido(itens.add(taxa).subtract(desconto), itens, taxa, saldo));
                }
            }, args.toArray());
        } catch (RuntimeException e) {
            log.warn("Acesso externo: não consegui ler as vendas da API Financeira: {}", e.getMessage());
            return out;
        }
        // dia com venda ainda sem valores: melhor vazio (o BI espera) do que um total pela metade
        somas.entrySet().removeIf(e -> e.getValue().incompleta);
        somas.forEach((k, s) -> out.put(k, new Valores(s.itens, s.taxa, s.canceladosPagos, s.itensCanceladosPagos,
                s.cancelados, s.gmvCancelados, List.copyOf(s.pedidos))));
        return out;
    }
}
