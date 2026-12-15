package com.precificacao.precificacao.cardapio;

import com.precificacao.precificacao.cardapio.CardapioModelos.Cardapio;
import com.precificacao.precificacao.cardapio.CardapioModelos.Catalogo;
import com.precificacao.precificacao.cardapio.CardapioModelos.Categoria;
import com.precificacao.precificacao.cardapio.CardapioModelos.Grupo;
import com.precificacao.precificacao.cardapio.CardapioModelos.Item;
import com.precificacao.precificacao.cardapio.CardapioModelos.Opcao;
import com.precificacao.precificacao.cardapio.CardapioRepository.Pausa;
import com.precificacao.precificacao.cardapio.MensagensItens.Mudancas;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ComplementoObrigatorioTest {

    static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-12-15T19:00:00-03:00");

    static Opcao op(String id, String nome, boolean pausada) {
        return new Opcao(id, null, nome, pausada ? CardapioModelos.PAUSADO : CardapioModelos.DISPONIVEL,
                BigDecimal.ZERO, null, null, null);
    }

    static Item item(String nome, Grupo... g) {
        return new Item(nome, null, nome, null, null, null, CardapioModelos.DISPONIVEL, BigDecimal.TEN, null, null, 0,
                List.of(g));
    }

    static Pausa pausa(String id, String nome) {
        return new Pausa(1, "m", "cat", CardapioModelos.COMPLEMENTO, id, "DEFAULT", nome, "Bebida", "PAUSADO", null,
                AGORA, null, false);
    }

    @Test
    void avisaSoComplementoObrigatorioEDizQuandoOItemTrava() {
        // combo: bebida obrigatória com 2 opções, as duas pausadas → trava
        Grupo bebidaCombo = new Grupo("g1", "Escolha a bebida", CardapioModelos.DISPONIVEL, 1, 1,
                List.of(op("coca", "Coca 350ml", true), op("guarana", "Guaraná 350ml", true)));
        // lanche: mesma Coca num grupo obrigatório que ainda tem suco → não trava
        Grupo bebidaLanche = new Grupo("g2", "Bebida", CardapioModelos.DISPONIVEL, 1, 1,
                List.of(op("coca", "Coca 350ml", true), op("suco", "Suco", false)));
        // adicional opcional pausado: não é obrigatório
        Grupo adicionais = new Grupo("g3", "Adicionais", CardapioModelos.DISPONIVEL, 0, 3,
                List.of(op("bacon", "Bacon extra", true)));
        Cardapio c = new Cardapio("m", AGORA, List.of(new Catalogo("cat", "DEFAULT", CardapioModelos.DISPONIVEL,
                List.of(new Categoria("k", "Lanches", CardapioModelos.DISPONIVEL, 0, List.of(
                        item("Combo X-Bacon", bebidaCombo, adicionais), item("X-Salada", bebidaLanche)))))));

        List<MensagensItens.Obrigatorio> obs = MonitorItensService.obrigatorios(c,
                List.of(pausa("coca", "Coca 350ml"), pausa("bacon", "Bacon extra")));
        assertThat(obs).hasSize(1);
        assertThat(obs.get(0).pausa().nome()).isEqualTo("Coca 350ml");

        String texto = MensagensItens.mensagemObrigatorios(List.of(new Mudancas("m", "Burger Moema", List.of(), List.of(), obs)));
        assertThat(texto).startsWith("🚨 *Burger Moema*\n⏸️ *Complemento obrigatório pausado:* Coca 350ml")
                .contains("⛔ *Item indisponível: o cliente não consegue pedir* Combo X-Bacon (grupo \"Escolha a bebida\" ficou sem opção)")
                .contains("⚠️ Ainda dá para pedir com outra opção, mas fica sem esta: X-Salada")
                .doesNotContain("Bacon extra");
    }

    @Test
    void semComplementoObrigatorioNaoHaMensagem() {
        assertThat(MensagensItens.mensagemObrigatorios(List.of(new Mudancas("m", "Loja", List.of(), List.of())))).isEmpty();
    }
}
