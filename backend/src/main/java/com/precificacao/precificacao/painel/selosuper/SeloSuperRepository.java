package com.precificacao.precificacao.painel.selosuper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class SeloSuperRepository {

    public record Nivel(String chave, LocalDate competencia, int nivel, String registradoPor, OffsetDateTime registradoEm) {
    }

    public record Avaliacao(String merchantId, BigDecimal nota, Integer total, String status, String detalhe,
                            OffsetDateTime atualizadoEm) {
    }

    private final JdbcTemplate jdbc;

    public SeloSuperRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void salvarNivel(String chave, LocalDate competencia, Integer nivel, String usuario) {
        if (nivel == null) {
            jdbc.update("DELETE FROM super_nivel WHERE chave = ? AND competencia = ?", chave, Date.valueOf(competencia));
            return;
        }
        jdbc.update("""
                INSERT INTO super_nivel (chave, competencia, nivel, registrado_por, registrado_em) VALUES (?,?,?,?, now())
                ON CONFLICT (chave, competencia) DO UPDATE SET nivel = EXCLUDED.nivel,
                    registrado_por = EXCLUDED.registrado_por, registrado_em = now()
                """, chave, Date.valueOf(competencia), nivel, usuario);
    }

    /** Níveis registrados até a data, do mais recente para o mais antigo, por loja. */
    public Map<String, List<Nivel>> niveis(LocalDate ate) {
        Map<String, List<Nivel>> out = new HashMap<>();
        jdbc.query("SELECT * FROM super_nivel WHERE competencia <= ? ORDER BY chave, competencia DESC",
                rs -> {
                    Nivel n = new Nivel(rs.getString("chave"), rs.getDate("competencia").toLocalDate(), rs.getInt("nivel"),
                            rs.getString("registrado_por"), rs.getObject("registrado_em", OffsetDateTime.class));
                    out.computeIfAbsent(n.chave(), k -> new java.util.ArrayList<>()).add(n);
                }, Date.valueOf(ate));
        return out;
    }

    public void salvarAvaliacao(Avaliacao a) {
        jdbc.update("""
                INSERT INTO super_avaliacao (merchant_id, nota, total, status, detalhe, atualizado_em) VALUES (?,?,?,?,?, now())
                ON CONFLICT (merchant_id) DO UPDATE SET nota = EXCLUDED.nota, total = EXCLUDED.total,
                    status = EXCLUDED.status, detalhe = EXCLUDED.detalhe, atualizado_em = now()
                """, a.merchantId(), a.nota(), a.total(), a.status(), corta(a.detalhe()));
    }

    public Map<String, Avaliacao> avaliacoes() {
        Map<String, Avaliacao> out = new HashMap<>();
        jdbc.query("SELECT * FROM super_avaliacao", rs -> {
            out.put(rs.getString("merchant_id"), new Avaliacao(rs.getString("merchant_id"), rs.getBigDecimal("nota"),
                    (Integer) rs.getObject("total"), rs.getString("status"), rs.getString("detalhe"),
                    rs.getObject("atualizado_em", OffsetDateTime.class)));
        });
        return out;
    }

    /** Nome de cada código de cancelamento, como o Analytics do iFood devolve. */
    public Map<String, String> motivosPorCodigo() {
        Map<String, String> out = new HashMap<>();
        jdbc.query("SELECT codigo, max(motivo) FROM painel_cancelamento WHERE motivo <> '' GROUP BY codigo",
                rs -> {
                    out.put(rs.getString(1), rs.getString(2));
                });
        return out;
    }

    private static String corta(String s) {
        return s == null || s.length() <= 300 ? s : s.substring(0, 300);
    }
}
