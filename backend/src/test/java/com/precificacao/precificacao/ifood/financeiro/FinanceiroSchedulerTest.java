package com.precificacao.precificacao.ifood.financeiro;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class FinanceiroSchedulerTest {

    @Test
    void diaNormalBusca15DiasAteOntem() {
        LocalDate[] j = FinanceiroScheduler.janela(LocalDate.of(2026, 12, 4)); // sexta
        assertThat(j[0]).isEqualTo(LocalDate.of(2026, 11, 19));
        assertThat(j[1]).isEqualTo(LocalDate.of(2026, 12, 3));
    }

    @Test
    void segundaBusca45Dias() {
        LocalDate[] j = FinanceiroScheduler.janela(LocalDate.of(2026, 12, 7)); // segunda
        assertThat(j[0]).isEqualTo(LocalDate.of(2026, 10, 23));
        assertThat(j[1]).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void guarda13MesesInteiros() {
        assertThat(FinanceiroScheduler.limiteRetencao(LocalDate.of(2026, 12, 6))).isEqualTo(LocalDate.of(2025, 11, 1));
    }
}
