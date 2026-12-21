package com.precificacao.precificacao.painel.ajuste;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Ajustes no cardápio (marcas menores nos gráficos do painel, com descrição). */
@Repository
public class AjusteCardapioRepository {

    public record Ajuste(long id, String chave, LocalDate dia, String descricao, String criadoPor,
                         OffsetDateTime criadoEm, String editadoPor, OffsetDateTime editadoEm) {
    }

    private static final RowMapper<Ajuste> MAPA = (rs, n) -> new Ajuste(rs.getLong("id"), rs.getString("chave"),
            rs.getDate("dia").toLocalDate(), rs.getString("descricao"), rs.getString("criado_por"),
            rs.getObject("criado_em", OffsetDateTime.class), rs.getString("editado_por"),
            rs.getObject("editado_em", OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    public AjusteCardapioRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Ajuste> listar(List<String> chaves, LocalDate de, LocalDate ate) {
        if (chaves.isEmpty()) {
            return List.of();
        }
        return jdbc.query("SELECT * FROM painel_ajuste_cardapio WHERE chave = ANY (?) AND dia BETWEEN ? AND ? ORDER BY dia, id",
                ps -> {
                    ps.setArray(1, ps.getConnection().createArrayOf("varchar", chaves.toArray()));
                    ps.setDate(2, Date.valueOf(de));
                    ps.setDate(3, Date.valueOf(ate));
                }, MAPA);
    }

    public Optional<Ajuste> buscar(long id) {
        return jdbc.query("SELECT * FROM painel_ajuste_cardapio WHERE id = ?", MAPA, id).stream().findFirst();
    }

    public Ajuste criar(String chave, LocalDate dia, String descricao, String usuario) {
        Long id = jdbc.queryForObject("""
                INSERT INTO painel_ajuste_cardapio (chave, dia, descricao, criado_por) VALUES (?, ?, ?, ?) RETURNING id""",
                Long.class, chave, Date.valueOf(dia), descricao, usuario);
        return buscar(id).orElseThrow();
    }

    public Optional<Ajuste> editar(long id, LocalDate dia, String descricao, String usuario) {
        jdbc.update("""
                UPDATE painel_ajuste_cardapio SET dia = ?, descricao = ?, editado_por = ?, editado_em = now() WHERE id = ?""",
                Date.valueOf(dia), descricao, usuario, id);
        return buscar(id);
    }

    public boolean excluir(long id) {
        return jdbc.update("DELETE FROM painel_ajuste_cardapio WHERE id = ?", id) > 0;
    }
}
