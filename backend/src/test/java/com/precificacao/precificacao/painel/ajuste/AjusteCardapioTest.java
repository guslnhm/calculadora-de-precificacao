package com.precificacao.precificacao.painel.ajuste;

import com.precificacao.precificacao.controller.AjusteCardapioController;
import com.precificacao.precificacao.controller.AjusteCardapioController.AjusteRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Ajustes no cardápio: vários por semana, cada um com dia e descrição; lista por loja ou lojas somadas. */
@SpringBootTest
class AjusteCardapioTest {

    @Autowired AjusteCardapioController api;

    @Test
    void variosAjustesPorSemanaComDescricao() {
        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setAttribute("usuarioNome", "Gustavo");
        LocalDate seg = LocalDate.of(2026, 11, 30);
        var a = api.criar(new AjusteRequest("aj-loja-a", seg, "  Fotos novas nas pizzas  "), http);
        api.criar(new AjusteRequest("aj-loja-a", seg.plusDays(2), "Descrição do combo reescrita"), http);
        api.criar(new AjusteRequest("aj-loja-b", seg.plusDays(3), "Preço da média -R$ 2"), http);

        assertThat(a.descricao()).isEqualTo("Fotos novas nas pizzas");
        assertThat(a.criadoPor()).isEqualTo("Gustavo");
        assertThat(api.listar("aj-loja-a", seg, seg.plusDays(6))).hasSize(2);
        assertThat(api.listar("aj-loja-a,aj-loja-b", seg, seg.plusDays(6))).hasSize(3);
        assertThat(api.listar("aj-loja-a", seg.plusDays(7), seg.plusDays(13))).isEmpty();

        var e = api.editar(a.id(), new AjusteRequest(null, seg.plusDays(1), "Fotos novas em 6 pizzas"), http);
        assertThat(e.dia()).isEqualTo(seg.plusDays(1));
        assertThat(e.descricao()).isEqualTo("Fotos novas em 6 pizzas");
        assertThat(e.editadoPor()).isEqualTo("Gustavo");

        assertThat(api.excluir(a.id())).containsEntry("ok", true);
        assertThat(api.listar("aj-loja-a", seg, seg.plusDays(6))).hasSize(1);

        assertThatThrownBy(() -> api.criar(new AjusteRequest("aj-loja-a", seg, "   "), http))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> api.criar(new AjusteRequest("aj-loja-a,aj-loja-b", seg, "x"), http))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> api.criar(new AjusteRequest("aj-loja-a", LocalDate.now().plusDays(5), "x"), http))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
