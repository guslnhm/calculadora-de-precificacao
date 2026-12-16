package com.precificacao.precificacao.cmv;

import com.precificacao.precificacao.cardapio.CardapioModelos.Cardapio;
import com.precificacao.precificacao.cardapio.CardapioModelos.Catalogo;
import com.precificacao.precificacao.cardapio.CardapioModelos.Categoria;
import com.precificacao.precificacao.cardapio.CardapioModelos.Item;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PrecosIfoodTest {

    static Item item(String id, String nome, String preco) {
        return new Item(id, null, nome, null, null, null, "AVAILABLE", new BigDecimal(preco), null, null, 0, List.of());
    }

    @Test
    void pelovinculoEPeloNome() {
        Cardapio c = new Cardapio("m", OffsetDateTime.now(), List.of(new Catalogo("cat", "DEFAULT", "AVAILABLE", List.of(
                new Categoria("k", "Pokes", "AVAILABLE", 0, List.of(
                        item("i1", "Poke Salmão Tradicional", "44.90"),
                        item("i2", "Poke Atum", "46.90"),
                        item("i3", "Coca-Cola Lata 350ml", "7.00"),
                        item("i4", "Coca-Cola 2L", "14.00")))))));
        List<PrecosIfood.ItemCalc> calc = List.of(
                new PrecosIfood.ItemCalc(1, "Poke Salmao Tradicional"),   // nome igual (sem acento)
                new PrecosIfood.ItemCalc(2, "Poke de atum especial"),     // só pelo vínculo
                new PrecosIfood.ItemCalc(3, "Coca Cola lata 350 ml"),
                new PrecosIfood.ItemCalc(4, "Combo da casa"));            // nada parecido
        Map<Long, PrecosIfood.Preco> p = PrecosIfood.precos(calc, c, Map.of("i2", 2L));
        assertThat(p.get(1L).preco()).isEqualByComparingTo("44.90");
        assertThat(p.get(1L).ligacao()).isEqualTo("NOME");
        assertThat(p.get(2L).ligacao()).isEqualTo("VINCULO");
        assertThat(p.get(3L).preco()).isEqualByComparingTo("7.00");
        assertThat(p).doesNotContainKey(4L);
    }
}
