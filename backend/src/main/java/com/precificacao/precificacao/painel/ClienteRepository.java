package com.precificacao.precificacao.painel;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Clientes (donos das lojas) e as lojas do painel ligadas a cada um. */
@Repository
public class ClienteRepository {

    public record Cliente(int id, String nome, List<String> chaves) {
    }

    /** Loja do BI agrupada pelo nome da loja (o "cliente" no BI antigo) e as chaves do painel das operações dela. */
    public record SugestaoBi(String nome, List<String> chaves) {
    }

    private final JdbcTemplate jdbc;

    public ClienteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Cliente> listar() {
        Map<Integer, String> nomes = new LinkedHashMap<>();
        jdbc.query("SELECT id, nome FROM painel_cliente ORDER BY lower(nome)",
                rs -> {
                    nomes.put(rs.getInt(1), rs.getString(2));
                });
        Map<Integer, List<String>> chaves = new LinkedHashMap<>();
        jdbc.query("SELECT cliente_id, chave FROM painel_cliente_loja ORDER BY chave",
                rs -> {
                    chaves.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>()).add(rs.getString(2));
                });
        List<Cliente> out = new ArrayList<>();
        nomes.forEach((id, nome) -> out.add(new Cliente(id, nome, chaves.getOrDefault(id, List.of()))));
        return out;
    }

    public boolean existe(int id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM painel_cliente WHERE id = ?", Integer.class, id);
        return n != null && n > 0;
    }

    public Integer idPeloNome(String nome) {
        List<Integer> ids = jdbc.queryForList("SELECT id FROM painel_cliente WHERE lower(nome) = lower(?)",
                Integer.class, nome);
        return ids.isEmpty() ? null : ids.get(0);
    }

    @Transactional
    public int criar(String nome, Collection<String> chaves) {
        Integer id = jdbc.queryForObject("INSERT INTO painel_cliente (nome) VALUES (?) RETURNING id", Integer.class, nome);
        trocarLojas(id, chaves);
        return id;
    }

    @Transactional
    public void atualizar(int id, String nome, Collection<String> chaves) {
        if (nome != null) {
            jdbc.update("UPDATE painel_cliente SET nome = ? WHERE id = ?", nome, id);
        }
        if (chaves != null) {
            trocarLojas(id, chaves);
        }
    }

    /** As lojas passam a ser exatamente estas; uma loja que era de outro cliente muda de dono. */
    private void trocarLojas(int id, Collection<String> chaves) {
        jdbc.update("DELETE FROM painel_cliente_loja WHERE cliente_id = ?", id);
        for (String c : new LinkedHashSet<>(chaves)) {
            jdbc.update("""
                    INSERT INTO painel_cliente_loja (chave, cliente_id) VALUES (?, ?)
                    ON CONFLICT (chave) DO UPDATE SET cliente_id = EXCLUDED.cliente_id
                    """, c, id);
        }
    }

    /** Liga a loja ao cliente só se ela ainda não tem cliente (não tira loja de ninguém). */
    public boolean ligarSeLivre(int id, String chave) {
        return jdbc.update("INSERT INTO painel_cliente_loja (chave, cliente_id) VALUES (?, ?) ON CONFLICT (chave) DO NOTHING",
                chave, id) > 0;
    }

    public void apagar(int id) {
        jdbc.update("DELETE FROM painel_cliente WHERE id = ?", id);
    }

    public Set<String> chavesComCliente() {
        return new LinkedHashSet<>(jdbc.queryForList("SELECT chave FROM painel_cliente_loja", String.class));
    }

    /** Lojas do BI (nome da loja) com as chaves do painel das operações delas: a loja do iFood vinculada ou "bi:<id>". */
    public List<SugestaoBi> sugestoesBi() {
        Map<String, Set<String>> porLoja = new LinkedHashMap<>();
        jdbc.query("""
                SELECT DISTINCT trim(b.loja) AS loja, COALESCE(v.merchant_id, 'bi:' || b.id_operacao) AS chave
                FROM painel_bi_periodo b LEFT JOIN painel_operacao_vinculo v ON v.id_operacao = b.id_operacao
                WHERE b.id_operacao IS NOT NULL AND b.loja IS NOT NULL AND trim(b.loja) <> ''
                ORDER BY 1, 2
                """, rs -> {
                    porLoja.computeIfAbsent(rs.getString(1), k -> new LinkedHashSet<>()).add(rs.getString(2));
                });
        List<SugestaoBi> out = new ArrayList<>();
        porLoja.forEach((nome, chaves) -> out.add(new SugestaoBi(nome, new ArrayList<>(chaves))));
        return out;
    }
}
