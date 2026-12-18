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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loja nova: traz os itens do cardápio do iFood para a calculadora, juntando os cardápios de TODAS as unidades da
 * loja: o mesmo nome nas várias unidades vira um item só (o custo é da loja), com o preço de cada unidade guardado.
 * Sem complementos. Só para loja que ainda não tem itens (as que já existem só são ligadas).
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

    public record UnidadeIfood(String merchantId, String nome, String apelido, boolean principal, OffsetDateTime lidoEm,
                               String erro) {
    }

    /** O item numa unidade: id e preço no cardápio daquela unidade. */
    public record Oferta(String merchantId, String ifoodId, BigDecimal preco, boolean pausado) {
    }

    /**
     * Um item da futura loja: o mesmo nome em uma ou mais unidades.
     *
     * @param situacao COMUM_IGUAL (todas as unidades, mesmo preço), COMUM_DIFERENTE (todas, preços diferentes) ou
     *                 EXCLUSIVO (só em parte das unidades)
     */
    public record ItemImportar(String chave, String nome, String descricao, String categoria, boolean pausado,
                               List<Oferta> ofertas, String situacao) {
    }

    public record Previa(List<UnidadeIfood> unidades, boolean podeImportar, String motivo, List<ItemImportar> itens,
                         Map<String, Object> resumo) {
    }

    public Previa previa(long lojaId) {
        List<String[]> us = jdbc.query("""
                SELECT li.merchant_id, COALESCE(m.nome, li.nome_ifood, li.merchant_id), li.principal
                FROM loja_ifood li LEFT JOIN ifood_merchant m ON m.merchant_id = li.merchant_id
                WHERE li.loja_id = ? AND li.ativo ORDER BY li.principal DESC, 2""",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), String.valueOf(rs.getBoolean(3))}, lojaId);
        if (us.isEmpty()) {
            return new Previa(List.of(), false, "Loja ainda não ligada ao iFood (ligue na aba Lojas).", List.of(), Map.of());
        }
        int itensAtivos = itensAtivos(lojaId);

        List<UnidadeIfood> unidades = new ArrayList<>();
        Map<String, ItemImportarAcumulado> porChave = new LinkedHashMap<>();
        for (int k = 0; k < us.size(); k++) {
            String m = us.get(k)[0], nome = us.get(k)[1];
            boolean principal = k == 0;
            Cardapio c;
            try {
                c = cardapios.cardapio(m, false);
            } catch (RuntimeException e) {
                unidades.add(new UnidadeIfood(m, nome, CmvService.apelido(nome), principal, null,
                        "Não consegui ler o cardápio desta unidade: " + e.getMessage()));
                continue;
            }
            unidades.add(new UnidadeIfood(m, nome, CmvService.apelido(nome), principal, c.lidoEm(), null));
            Set<String> vistos = new HashSet<>();
            for (Catalogo cat : c.catalogos()) {
                for (Categoria cg : cat.categorias()) {
                    for (Item i : cg.itens()) {
                        if (i.preco() == null || !vistos.add(i.id())) {
                            continue;
                        }
                        String chave = NomesParecidos.normalizar(i.nome());
                        if (chave.isEmpty()) {
                            continue;
                        }
                        ItemImportarAcumulado a = porChave.computeIfAbsent(chave,
                                x -> new ItemImportarAcumulado(chave, i.nome(), i.descricao(), cg.nome()));
                        if (a.ofertas.stream().noneMatch(o -> o.merchantId().equals(m))) {
                            a.ofertas.add(new Oferta(m, i.id(), i.preco(), i.pausado() || cg.pausada()));
                        }
                    }
                }
            }
        }
        long lidas = unidades.stream().filter(u -> u.erro() == null).count();
        List<ItemImportar> itens = new ArrayList<>();
        int comunsIguais = 0, comunsDiferentes = 0;
        Map<String, Integer> exclusivos = new LinkedHashMap<>();
        for (ItemImportarAcumulado a : porChave.values()) {
            boolean emTodas = a.ofertas.size() == lidas;
            boolean mesmoPreco = a.ofertas.stream().map(o -> o.preco().stripTrailingZeros()).distinct().count() == 1;
            String situacao = !emTodas ? "EXCLUSIVO" : mesmoPreco ? "COMUM_IGUAL" : "COMUM_DIFERENTE";
            if (lidas > 1) {
                if ("COMUM_IGUAL".equals(situacao)) {
                    comunsIguais++;
                } else if ("COMUM_DIFERENTE".equals(situacao)) {
                    comunsDiferentes++;
                } else {
                    for (Oferta o : a.ofertas) {
                        unidades.stream().filter(u -> u.merchantId().equals(o.merchantId())).findFirst()
                                .ifPresent(u -> exclusivos.merge(u.apelido(), 1, Integer::sum));
                    }
                }
            }
            boolean pausado = a.ofertas.stream().allMatch(Oferta::pausado);
            itens.add(new ItemImportar(a.chave, a.nome, a.descricao, a.categoria, pausado, List.copyOf(a.ofertas),
                    lidas > 1 ? situacao : "COMUM_IGUAL"));
        }
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("itens", itens.size());
        resumo.put("unidades", lidas);
        resumo.put("comunsIguais", comunsIguais);
        resumo.put("comunsDiferentes", comunsDiferentes);
        resumo.put("exclusivos", exclusivos);
        String motivo = itensAtivos == 0 ? null
                : "A loja já tem " + itensAtivos + " itens: para loja que já existe, só a ligação (nada é importado).";
        return new Previa(unidades, itensAtivos == 0 && lidas > 0, motivo, itens, resumo);
    }

    private static final class ItemImportarAcumulado {
        final String chave, nome, descricao, categoria;
        final List<Oferta> ofertas = new ArrayList<>();

        ItemImportarAcumulado(String chave, String nome, String descricao, String categoria) {
            this.chave = chave;
            this.nome = nome;
            this.descricao = descricao;
            this.categoria = categoria;
        }
    }

    /**
     * Cria um item por nome escolhido, com o preço de cada unidade (a principal no próprio item, as outras em
     * item_preco_unidade), e liga o item ao item do iFood de cada unidade.
     */
    @Transactional
    public int importar(long lojaId, Collection<String> chaves, String usuario) {
        Previa p = previa(lojaId);
        if (!p.podeImportar()) {
            throw new IllegalArgumentException(p.motivo() != null ? p.motivo() : "Não consegui ler o cardápio do iFood");
        }
        Set<String> pedidos = new HashSet<>(chaves);
        String principal = p.unidades().get(0).merchantId();
        OffsetDateTime agora = OffsetDateTime.now();
        int criados = 0;
        for (ItemImportar i : p.itens()) {
            if (!pedidos.contains(i.chave())) {
                continue;
            }
            BigDecimal precoPrincipal = i.ofertas().stream().filter(o -> o.merchantId().equals(principal))
                    .map(Oferta::preco).findFirst().orElse(null);
            String nome = i.nome().strip();
            Long id = jdbc.queryForObject("""
                    INSERT INTO itens (loja_id, nome_item, cmv, preco_venda_atual_ifood, ativo, comercializado,
                                       criado_em, atualizado_em)
                    VALUES (?, ?, 0, ?, true, true, now(), now()) RETURNING id""", Long.class,
                    lojaId, nome.length() > 150 ? nome.substring(0, 150) : nome, precoPrincipal);
            criados++;
            for (Oferta o : i.ofertas()) {
                if (!o.merchantId().equals(principal)) {
                    jdbc.update("""
                            INSERT INTO item_preco_unidade (item_id, merchant_id, preco) VALUES (?, ?, ?)
                            ON CONFLICT (item_id, merchant_id) DO UPDATE SET preco = EXCLUDED.preco, atualizado_em = now()""",
                            id, o.merchantId(), o.preco());
                }
                reajuste.salvarVinculo(o.merchantId(), CardapioModelos.ITEM, o.ifoodId(), i.nome(), id, false,
                        "IMPORTACAO", null, usuario, agora);
            }
        }
        return criados;
    }

    private int itensAtivos(long lojaId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM itens WHERE loja_id = ? AND ativo", Integer.class, lojaId);
        return n == null ? 0 : n;
    }
}
