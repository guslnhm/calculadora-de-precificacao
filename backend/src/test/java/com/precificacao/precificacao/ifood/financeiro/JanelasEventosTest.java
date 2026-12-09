package com.precificacao.precificacao.ifood.financeiro;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JanelasEventosTest {

    @Test
    void janelasSeSobrepoemUmaSemanaECobremTudo() {
        LocalDate de = LocalDate.of(2026, 5, 25), ate = LocalDate.of(2026, 9, 21);
        List<LocalDate[]> js = FinanceiroIfoodClient.janelasEventos(de, ate);
        assertThat(js.get(0)).containsExactly(de, LocalDate.of(2026, 6, 23));
        assertThat(js.get(1)[0]).isEqualTo(LocalDate.of(2026, 6, 17));
        assertThat(js.get(js.size() - 1)[1]).isEqualTo(ate);
        // toda semana (seg–dom) do período cabe inteira em alguma janela
        for (LocalDate s = de; !s.plusDays(6).isAfter(ate); s = s.plusDays(7)) {
            LocalDate ini = s, fim = s.plusDays(6);
            assertThat(js).anyMatch(j -> !j[0].isAfter(ini) && !j[1].isBefore(fim));
        }
        for (LocalDate[] j : js) {
            assertThat(j[1].toEpochDay() - j[0].toEpochDay()).isLessThan(FinanceiroIfoodClient.MAX_DIAS_EVENTOS);
        }
    }

    @Test
    void periodoCurtoUmaJanela() {
        LocalDate de = LocalDate.of(2026, 9, 22), ate = LocalDate.of(2026, 9, 27);
        assertThat(FinanceiroIfoodClient.janelasEventos(de, ate)).hasSize(1);
    }
}
