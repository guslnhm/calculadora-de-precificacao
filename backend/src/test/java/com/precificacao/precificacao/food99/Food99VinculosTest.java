package com.precificacao.precificacao.food99;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Food99VinculosTest {

    @Test
    void vinculaPeloNomeSoQuandoNaoHaDuvida() {
        List<Food99Vinculos.Candidato> c = List.of(
                new Food99Vinculos.Candidato("m-placid", List.of("Placid Burger")),
                new Food99Vinculos.Candidato("bi:97", List.of("Vorace Pizzaria", "Vorace")),
                new Food99Vinculos.Candidato("m-bravo1", List.of("Bravo Águas Claras")),
                new Food99Vinculos.Candidato("m-bravo2", List.of("Bravo Asa Sul")));
        assertThat(Food99Vinculos.escolher("Placid Burger", c)).isEqualTo("m-placid");
        assertThat(Food99Vinculos.escolher("VORACE PIZZARIA", c)).isEqualTo("bi:97");
        assertThat(Food99Vinculos.escolher("Bravo Asa Sul", c)).isEqualTo("m-bravo2");
        assertThat(Food99Vinculos.escolher("Loja Desconhecida", c)).isNull();
        assertThat(Food99Vinculos.escolher(null, c)).isNull();
    }
}
