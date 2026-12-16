package com.precificacao.precificacao.lojaifood;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SugestaoLojasTest {

    @Test
    void marcaComUnidade() {
        assertThat(SugestaoLojas.nota("Bravo Hamburgueria", "Bravo Hamburgueria - 103 Sul")).isGreaterThanOrEqualTo(0.9);
        assertThat(SugestaoLojas.nota("Milkylab", "Milkylab Açaí e Milkshake - Águas Claras")).isGreaterThanOrEqualTo(0.9);
        assertThat(SugestaoLojas.nota("El Patron", "El Patrón Mexican Food - Jardim Botânico")).isGreaterThanOrEqualTo(0.9);
        assertThat(SugestaoLojas.nota("Milkylab", "Milky Smile - Milkshakes :) Jaguaribe")).isLessThan(SugestaoLojas.MINIMO);
        assertThat(SugestaoLojas.nota("Bravo Hamburgueria", "Lux Hamburgueria")).isLessThan(SugestaoLojas.MINIMO);
        assertThat(SugestaoLojas.marca("Açaí Puríssimo - 310 Norte 🥇")).isEqualTo("Açaí Puríssimo");
        assertThat(SugestaoLojas.marca("Bão Que Só | Empório Mineiro")).isEqualTo("Bão Que Só");
    }

    @Test
    void cadaUnidadeVaiParaAMelhorLoja() {
        List<SugestaoLojas.Loja> lojas = List.of(new SugestaoLojas.Loja(13, "Sunflower"),
                new SugestaoLojas.Loja(42, "Sunflower - Ribeirão Preto"));
        Map<String, double[]> s = SugestaoLojas.sugerir(lojas, List.of(
                new SugestaoLojas.Unidade("a", "Sunflower - Guará"),
                new SugestaoLojas.Unidade("b", "Sunflower Ribeirão Preto"),
                new SugestaoLojas.Unidade("c", "Qg - Águas Claras")));
        assertThat((long) s.get("a")[0]).isEqualTo(13);
        assertThat((long) s.get("b")[0]).isEqualTo(42);
        assertThat(s).doesNotContainKey("c");
    }
}
