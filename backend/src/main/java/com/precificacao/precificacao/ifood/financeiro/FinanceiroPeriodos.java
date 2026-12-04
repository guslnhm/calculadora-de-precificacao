package com.precificacao.precificacao.ifood.financeiro;

import com.precificacao.precificacao.painel.FonteFinanceiro;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lê os lançamentos do Financeiro já guardados (ifood_fin_evento) por loja e período. A data do lançamento é a do
 * pedido (referência); ocorrências sem pedido ficam no início do período de apuração.
 */
@Component
public class FinanceiroPeriodos implements FonteFinanceiro {

    /** Compõem o valor das vendas da loja (o STORE_SUBSIDY entra com o sinal trocado: é desconto bancado pela loja). */
    public static final Set<String> VENDAS = Set.of("ORDER_PAYMENT", "IFOOD_SUBSIDY", "INDUSTRY_SUBSIDY", "CHAIN_SUBSIDY",
            "DELIVERY_FEE_IFOOD", "SERVICE_FEE", "REFUND_SERVICE_FEE", "CONVENIENCE_FEE");
    public static final String DESCONTO_LOJA = "STORE_SUBSIDY";

    private static final String DIA = "coalesce((ref_data AT TIME ZONE 'America/Sao_Paulo')::date, periodo_inicio)";

    private final JdbcTemplate jdbc;

    public FinanceiroPeriodos(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Lista como literal de array do Postgres ({a,b}); ids são UUIDs, sem vírgula nem chave. */
    static String arranjo(Collection<String> ids) {
        return "{" + String.join(",", ids.stream().map(s -> s.replaceAll("[^0-9A-Za-z-]", "")).toList()) + "}";
    }

    @Override
    public Map<String, Resumo> resumo(Collection<String> merchants, LocalDate de, LocalDate ate) {
        Map<String, Resumo> out = new HashMap<>();
        if (merchants == null || merchants.isEmpty()) {
            return out;
        }
        String vendas = "'" + String.join("','", VENDAS) + "'";
        jdbc.query("""
                SELECT merchant_id,
                       coalesce(sum(valor) FILTER (WHERE nome IN (%s)), 0)
                         - coalesce(sum(valor) FILTER (WHERE nome = '%s'), 0) AS vendas,
                       coalesce(sum(valor) FILTER (WHERE impacto), 0) AS liquido,
                       coalesce(sum(valor) FILTER (WHERE nome = 'ORDER_PAYMENT' AND NOT impacto), 0) AS recebido
                FROM ifood_fin_evento
                WHERE merchant_id = ANY (?::varchar[]) AND %s BETWEEN ? AND ?
                GROUP BY merchant_id""".formatted(vendas, DESCONTO_LOJA, DIA),
                rs -> {
                    out.put(rs.getString(1), new Resumo(rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)));
                },
                arranjo(merchants), Date.valueOf(de), Date.valueOf(ate));
        return out;
    }

    @Override
    public List<Grupo> grupos(Collection<String> merchants, LocalDate de, LocalDate ate) {
        if (merchants == null || merchants.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                SELECT nome, coalesce(descricao, ''), coalesce(impacto, false), sum(valor)
                FROM ifood_fin_evento
                WHERE merchant_id = ANY (?::varchar[]) AND %s BETWEEN ? AND ?
                GROUP BY 1, 2, 3""".formatted(DIA),
                (rs, i) -> new Grupo(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getBigDecimal(4)),
                arranjo(merchants), Date.valueOf(de), Date.valueOf(ate));
    }
}
