package com.precificacao.precificacao.cmv;

import com.precificacao.precificacao.cardapio.CardapioModelos;
import com.precificacao.precificacao.cardapio.CardapioModelos.Cardapio;
import com.precificacao.precificacao.cardapio.CardapioModelos.Catalogo;
import com.precificacao.precificacao.cardapio.CardapioModelos.Categoria;
import com.precificacao.precificacao.cardapio.CardapioModelos.Item;
import com.precificacao.precificacao.cardapio.CardapioService;
import com.precificacao.precificacao.reajuste.NomesParecidos;
import com.precificacao.precificacao.reajuste.ReajusteRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loja nova: traz os itens do cardápio do iFood (unidade principal) para a calculadora, com o preço atual e já
 * ligados ao item do iFood. Sem complementos. Só para loja que ainda não tem itens (as que já existem só são ligadas).
 */
@Service
public class CmvImportacao {

    private final JdbcTemplate jdbc;
    private final CardapioService cardapios;
    private final ReajusteRepository reajuste;

    public CmvImportacao(JdbcTemplate jdbc, CardapioService cardapios, ReajusteRepository reajuste) {
        this.jdbc = jdbc;
        this.cardapios = cardapios;
        this.reajuste = reajuste;
    }

    public record ItemIfood(String ifoodId, String nome, String descricao, String categoria, BigDecimal preco,
                            boolean pausado) {
    }

    public record Previa(String merchantId, String unidade, OffsetDateTime lidoEm, boolean podeImportar,
                         String motivo, List<ItemIfood> itens) {
    }

    public Previa previa(long lojaId) {
        String[] u = principal(lojaId);
        if (u == null) {
            return new Previa(null, null, null, false, "Loja ainda não ligada ao iFood (ligue na aba Lojas).", List.of());
        }
        int itens = itensAtivos(lojaId);
        Cardapio c;
        try {
            c = cardapios.cardapio(u[0], false);
        } catch (RuntimeException e) {
            return new Previa(u[0], u[1], null, false, "Não consegui ler o cardápio do iFood agora: " + e.getMessage(), List.of());
        }
        List<ItemIfood> out = new ArrayList<>();
        Map<String, Boolean> vistos = new LinkedHashMap<>();
        for (Catalogo cat : c.catalogos()) {
            for (Categoria k : cat.categorias()) {
                for (Item i : k.itens()) {
                    if (i.preco() == null || vistos.putIfAbsent(i.id(), true) != null) {
                        continue;
                    }
                    out.add(new ItemIfood(i.id(), i.nome(), i.descricao(), k.nome(), i.preco(), i.pausado() || k.pausada()));
                }
            }
        }
        return new Previa(u[0], u[1], c.lidoEm(), itens == 0,
                itens == 0 ? null : "A loja já tem " + itens + " itens: para loja que já existe, só a ligação (nada é importado).",
                out);
    }

    /** Cria os itens escolhidos (nomes iguais viram um item só) e liga cada um ao item do iFood. */
    @Transactional
    public int importar(long lojaId, Collection<String> ifoodIds, String usuario) {
        Previa p = previa(lojaId);
        if (!p.podeImportar()) {
            throw new IllegalArgumentException(p.motivo());
        }
        Set<String> pedidos = new java.util.HashSet<>(ifoodIds);
        Map<String, Long> porNome = new HashMap<>();
        OffsetDateTime agora = OffsetDateTime.now();
        int criados = 0;
        for (ItemIfood i : p.itens()) {
            if (!pedidos.contains(i.ifoodId())) {
                continue;
            }
            String chave = NomesParecidos.normalizar(i.nome());
            Long id = porNome.get(chave);
            if (id == null) {
                String nome = i.nome().strip();
                id = jdbc.queryForObject("""
                        INSERT INTO itens (loja_id, nome_item, cmv, preco_venda_atual_ifood, ativo, comercializado,
                                           criado_em, atualizado_em)
                        VALUES (?, ?, 0, ?, true, true, now(), now()) RETURNING id""", Long.class,
                        lojaId, nome.length() > 150 ? nome.substring(0, 150) : nome, i.preco());
                porNome.put(chave, id);
                criados++;
            }
            reajuste.salvarVinculo(p.merchantId(), CardapioModelos.ITEM, i.ifoodId(), i.nome(), id, false, "IMPORTACAO",
                    null, usuario, agora);
        }
        return criados;
    }

    private int itensAtivos(long lojaId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM itens WHERE loja_id = ? AND ativo", Integer.class, lojaId);
        return n == null ? 0 : n;
    }

    /** [merchantId, nome] da unidade principal (ou a primeira), ou null sem unidade ligada. */
    private String[] principal(long lojaId) {
        List<String[]> l = jdbc.query("""
                SELECT li.merchant_id, COALESCE(m.nome, li.nome_ifood, li.merchant_id)
                FROM loja_ifood li LEFT JOIN ifood_merchant m ON m.merchant_id = li.merchant_id
                WHERE li.loja_id = ? AND li.ativo ORDER BY li.principal DESC, 2 LIMIT 1""",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, lojaId);
        return l.isEmpty() ? null : l.get(0);
    }
}
