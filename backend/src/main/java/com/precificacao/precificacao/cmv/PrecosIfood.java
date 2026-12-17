package com.precificacao.precificacao.cmv;

import com.precificacao.precificacao.cardapio.CardapioModelos.Cardapio;
import com.precificacao.precificacao.cardapio.CardapioModelos.Catalogo;
import com.precificacao.precificacao.cardapio.CardapioModelos.Categoria;
import com.precificacao.precificacao.cardapio.CardapioModelos.Item;
import com.precificacao.precificacao.reajuste.NomesParecidos;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Preço atual no iFood de cada item da calculadora, numa unidade: pelo vínculo salvo (reajuste) ou, sem vínculo,
 * pelo item do cardápio com o nome praticamente igual (≥ {@link #NOME_IGUAL}, sem empate). Nada é gravado.
 */
public final class PrecosIfood {

    public static final double NOME_IGUAL = 0.9;

    private PrecosIfood() {
    }

    public record ItemCalc(long id, String nome) {
    }

    public record Preco(BigDecimal preco, String ligacao) {
    }

    /** Itens (não complementos) do cardápio, um por id, na ordem dos catálogos. */
    static List<Item> itens(Cardapio c) {
        Map<String, Item> out = new LinkedHashMap<>();
        if (c == null || c.catalogos() == null) {
            return List.of();
        }
        for (Catalogo cat : c.catalogos()) {
            for (Categoria k : cat.categorias()) {
                for (Item i : k.itens()) {
                    if (i.preco() != null) {
                        out.putIfAbsent(i.id(), i);
                    }
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    /**
     * itemId da calculadora → preço no iFood desta unidade.
     *
     * @param vinculos ifoodId do item no iFood → itemId da calculadora (vínculos salvos desta unidade)
     */
    public static Map<Long, Preco> precos(List<ItemCalc> calc, Cardapio cardapio, Map<String, Long> vinculos) {
        Map<Long, Preco> out = new HashMap<>();
        List<Item> doIfood = itens(cardapio);
        List<Item> livres = new ArrayList<>();
        for (Item i : doIfood) {
            Long itemId = vinculos.get(i.id());
            if (itemId != null) {
                out.putIfAbsent(itemId, new Preco(i.preco(), "VINCULO"));
            } else {
                livres.add(i);
            }
        }
        // pelo nome: melhor item do iFood para cada item da calculadora, sem empate e sem dois itens no mesmo
        Map<String, double[]> melhorDoIfood = new HashMap<>(); // ifoodId → [itemId, nota]
        Map<Long, Item> escolha = new HashMap<>();
        for (ItemCalc ic : calc) {
            if (out.containsKey(ic.id())) {
                continue;
            }
            Item melhor = null;
            double nota = 0;
            boolean empate = false;
            for (Item i : livres) {
                double n = NomesParecidos.semelhanca(ic.nome(), i.nome());
                if (n > nota + 1e-9) {
                    nota = n;
                    melhor = i;
                    empate = false;
                } else if (Math.abs(n - nota) <= 1e-9 && melhor != null && n >= NOME_IGUAL
                        && melhor.preco().compareTo(i.preco()) != 0) {
                    empate = true;
                }
            }
            if (melhor == null || nota < NOME_IGUAL || empate) {
                continue;
            }
            double[] ja = melhorDoIfood.get(melhor.id());
            if (ja != null && ja[1] >= nota) {
                continue;
            }
            if (ja != null) {
                escolha.remove((long) ja[0]);
            }
            melhorDoIfood.put(melhor.id(), new double[]{ic.id(), nota});
            escolha.put(ic.id(), melhor);
        }
        escolha.forEach((id, i) -> out.put(id, new Preco(i.preco(), "NOME")));
        return out;
    }
}
