package com.precificacao.precificacao.food99;

import com.precificacao.precificacao.painel.Fonte99;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Números da API da 99 para o painel, já ligados às lojas do painel (food99_vinculo). */
@Component
public class Food99Painel implements Fonte99 {

    private final Food99Repository repo;
    private final Food99Properties props;

    public Food99Painel(Food99Repository repo, Food99Properties props) {
        this.repo = repo;
        this.props = props;
    }

    /** shop_id -> chave do painel; loja sem vínculo vira "99:<shop_id>". */
    Map<String, String> chaves() {
        Map<String, String> out = new HashMap<>();
        for (Food99Repository.LojaVinculo l : repo.lojasComVinculo()) {
            out.put(l.shopId(), l.chave() != null ? l.chave() : chaveSo99(l.shopId()));
        }
        return out;
    }

    static String chaveSo99(String shopId) {
        return "99:" + shopId;
    }

    @Override
    public List<Dia99> dias(LocalDate de, LocalDate ate) {
        Map<String, String> chaves = chaves();
        BigDecimal div = BigDecimal.valueOf(Math.max(1, props.divisorValores()));
        Map<String, Dia99> porChaveDia = new LinkedHashMap<>();
        for (Food99Repository.Dia d : repo.dias(de, ate)) {
            String chave = chaves.getOrDefault(d.shopId(), chaveSo99(d.shopId()));
            Dia99 novo = new Dia99(chave, d.dia(), d.pedidos(), d.cancelados(), reais(d.valorItens(), div),
                    reais(d.liquido(), div), reais(Math.abs(d.valeRefeicao()) + Math.abs(d.dinheiro()), div));
            porChaveDia.merge(chave + "|" + d.dia(), novo, (a, b) -> new Dia99(a.chave(), a.dia(),
                    a.pedidos() + b.pedidos(), a.cancelados() + b.cancelados(), a.itens().add(b.itens()),
                    a.liquido().add(b.liquido()), a.recebido().add(b.recebido())));
        }
        return new ArrayList<>(porChaveDia.values());
    }

    @Override
    public Map<String, LocalDate> coberturaDesde() {
        Map<String, LocalDate> out = new HashMap<>();
        for (Food99Repository.LojaVinculo l : repo.lojasComVinculo()) {
            if (l.historicoDesde() == null) {
                continue;
            }
            String chave = l.chave() != null ? l.chave() : chaveSo99(l.shopId());
            // várias lojas da 99 na mesma loja do painel: vale a cobertura mais curta
            out.merge(chave, l.historicoDesde(), (a, b) -> a.isAfter(b) ? a : b);
        }
        return out;
    }

    @Override
    public Map<String, String> lojasSo99() {
        Map<String, String> out = new HashMap<>();
        for (Food99Repository.LojaVinculo l : repo.lojasComVinculo()) {
            String chave = l.chave() != null ? l.chave() : chaveSo99(l.shopId());
            if (chave.startsWith("99:")) {
                out.put(chave, l.nome());
            }
        }
        return out;
    }

    private static BigDecimal reais(long centavos, BigDecimal div) {
        return BigDecimal.valueOf(centavos).divide(div, 2, RoundingMode.HALF_UP);
    }
}
