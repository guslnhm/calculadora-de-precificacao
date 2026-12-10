package com.precificacao.precificacao.painel.selosuper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.precificacao.precificacao.painel.base.BaseHistoricaService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Compara os cancelamentos do relatório de pedidos (origem e motivo) com o que a API Sales traz da mesma venda
 * (código de cancelamento e categoria do reembolso), para montar a regra do Super só com a API.
 */
@Component
public class CalibracaoCancelamentos {

    private final BaseHistoricaService base;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();

    public CalibracaoCancelamentos(BaseHistoricaService base, JdbcTemplate jdbc) {
        this.base = base;
        this.jdbc = jdbc;
    }

    /** Código(s) de cancelamento e categorias de reembolso/pagamento à loja de uma venda da API Sales. */
    public static String[] daApi(JsonNode venda) {
        TreeSet<String> codigos = new TreeSet<>();
        TreeSet<String> categorias = new TreeSet<>();
        for (JsonNode e : venda.path("orderEvents")) {
            JsonNode md = e.path("metadata");
            if (md.hasNonNull("cancelCode")) {
                codigos.add(md.path("cancelCode").asText());
            }
            if (md.path("payout").hasNonNull("category")) {
                categorias.add(md.path("payout").path("category").asText());
            }
            for (JsonNode en : md.path("entries")) {
                if (en.hasNonNull("cancellationCode")) {
                    codigos.add(en.path("cancellationCode").asText());
                }
            }
        }
        return new String[]{String.join("/", codigos), String.join(",", categorias)};
    }

    public Map<String, Object> calibrar(LocalDate de, LocalDate ate) {
        Map<String, String[]> relatorio = new HashMap<>();
        base.naBase(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT p.id_completo_pedido, p.origem_cancelamento, p.motivo_cancelamento
                    FROM public.pedidos p
                    WHERE p.status_final_pedido = 'CANCELADO' AND p.data_hora_pedido >= ? AND p.data_hora_pedido < ?""")) {
                ps.setObject(1, de.atStartOfDay());
                ps.setObject(2, ate.plusDays(1).atStartOfDay());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        relatorio.put(rs.getString(1), new String[]{rs.getString(2), rs.getString(3)});
                    }
                }
            }
            return null;
        });
        Map<String, Map<String, Object>> grupos = new TreeMap<>();
        int achadas = 0;
        List<String> ids = new ArrayList<>(relatorio.keySet());
        for (int i = 0; i < ids.size(); i += 500) {
            List<String> lote = ids.subList(i, Math.min(ids.size(), i + 500));
            List<Map<String, Object>> linhas = jdbc.queryForList(
                    "SELECT sale_id, json FROM ifood_fin_venda WHERE sale_id IN ("
                            + String.join(",", java.util.Collections.nCopies(lote.size(), "?")) + ")", lote.toArray());
            for (Map<String, Object> l : linhas) {
                achadas++;
                String[] rel = relatorio.get((String) l.get("sale_id"));
                String[] api;
                try {
                    api = daApi(json.readTree((String) l.get("json")));
                } catch (Exception e) {
                    api = new String[]{"?", "?"};
                }
                boolean loja = SeloSuperRegras.canceladoPelaLoja(rel[0], rel[1]);
                String chave = api[0] + " | " + api[1] + " | " + rel[0] + " | " + rel[1] + " | " + (loja ? "LOJA" : "-");
                Map<String, Object> g = grupos.computeIfAbsent(chave, k -> new LinkedHashMap<>(Map.of("n", 0)));
                g.put("n", (Integer) g.get("n") + 1);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("canceladosNoRelatorio", relatorio.size());
        out.put("achadosNaApi", achadas);
        out.put("grupos", grupos);
        return out;
    }
}
