package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.AcessoException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AvaliacoesControllerTest {

    @Test
    void datasViramIso8601EmUtc() {
        assertThat(AvaliacoesController.data("2026-12-01")).isEqualTo("2026-12-01T00:00:00Z");
        assertThat(AvaliacoesController.data("2026-12-01T10:30:00Z")).isEqualTo("2026-12-01T10:30:00Z");
        assertThat(AvaliacoesController.data(null)).isNull();
        assertThatThrownBy(() -> AvaliacoesController.data("01/12/2026")).isInstanceOf(AcessoException.class);
    }

    @Test
    void idsSoUuid() {
        assertThat(AvaliacoesController.uuid("a26c8718-b1f5-44a0-8f06-ecc71ddfcd5a")).isNotNull();
        assertThatThrownBy(() -> AvaliacoesController.uuid("../merchants")).isInstanceOf(AcessoException.class);
    }

    @Test
    void mensagensDosErrosDoIfood() {
        assertThat(AvaliacoesController.mensagem(409, null)).contains("não aceita mais resposta");
        assertThat(AvaliacoesController.mensagem(422, "{\"error\":\"x\"}")).contains("recusou o texto").contains("Detalhe");
        assertThat(AvaliacoesController.mensagem(403, "")).contains("autorizar");
    }
}
