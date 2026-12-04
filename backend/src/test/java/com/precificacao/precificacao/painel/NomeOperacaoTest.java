package com.precificacao.precificacao.painel;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NomeOperacaoTest {

    @Test
    void poeAMarcaNaFrenteQuandoAOperacaoESoOBairro() {
        assertThat(PainelService.nomeOperacao("Expresso 400", "Anápolis")).isEqualTo("Expresso 400 - Anápolis");
        assertThat(PainelService.nomeOperacao("Ayumi", "Asa Norte")).isEqualTo("Ayumi - Asa Norte");
    }

    @Test
    void mantemQuandoAOperacaoJaTrazAMarca() {
        assertThat(PainelService.nomeOperacao("Na Brasa", "Pizzaria Na Brasa")).isEqualTo("Pizzaria Na Brasa");
        assertThat(PainelService.nomeOperacao("Deluxe", "Deluxe Burguers")).isEqualTo("Deluxe Burguers");
    }

    @Test
    void semOperacaoFicaAMarca() {
        assertThat(PainelService.nomeOperacao("Expresso 400", null)).isEqualTo("Expresso 400");
        assertThat(PainelService.nomeOperacao(null, "Anápolis")).isEqualTo("Anápolis");
    }
}
