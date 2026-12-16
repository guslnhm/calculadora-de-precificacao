package com.precificacao.precificacao.cmv;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** Guarda cada mudança de CMV de um item: valor novo, anterior, de onde veio e quem mudou. */
@Component
public class CmvHistorico {

    public static final String CADASTRO = "CADASTRO";
    public static final String MANUAL = "MANUAL";
    public static final String PLANILHA = "PLANILHA";
    public static final String IMPORTACAO = "IMPORTACAO";

    private final JdbcTemplate jdbc;

    public CmvHistorico(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Mudanca(BigDecimal cmv, BigDecimal anterior, String fonte, String usuario, OffsetDateTime quando) {
    }

    /** Registra se o CMV mudou (mesmo valor não vira linha). */
    public void registrar(long itemId, BigDecimal novo, BigDecimal anterior, String fonte) {
        novo = novo == null || novo.signum() == 0 ? null : novo;          // 0 = ainda sem custo
        anterior = anterior == null || anterior.signum() == 0 ? null : anterior;
        if (novo == null && anterior == null) {
            return;
        }
        if (novo != null && anterior != null && novo.compareTo(anterior) == 0) {
            return;
        }
        jdbc.update("INSERT INTO item_cmv_historico (item_id, cmv, anterior, fonte, usuario) VALUES (?,?,?,?,?)",
                itemId, novo, anterior, fonte, usuarioAtual());
    }

    public List<Mudanca> doItem(long itemId) {
        return jdbc.query("""
                SELECT cmv, anterior, fonte, usuario, criado_em FROM item_cmv_historico
                WHERE item_id = ? ORDER BY criado_em DESC, id DESC""",
                (rs, i) -> new Mudanca(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, OffsetDateTime.class)), itemId);
    }

    /** Nome de quem está logado nesta requisição (null fora de uma requisição). */
    static String usuarioAtual() {
        RequestAttributes r = RequestContextHolder.getRequestAttributes();
        Object nome = r == null ? null : r.getAttribute("usuarioNome", RequestAttributes.SCOPE_REQUEST);
        return nome == null ? null : nome.toString();
    }
}
