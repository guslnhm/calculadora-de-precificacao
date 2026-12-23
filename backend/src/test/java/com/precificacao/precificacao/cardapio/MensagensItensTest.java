package com.precificacao.precificacao.cardapio;

import com.precificacao.precificacao.cardapio.CardapioRepository.Pausa;
import com.precificacao.precificacao.cardapio.MensagensItens.Mudancas;
import com.precificacao.precificacao.cardapio.MensagensItens.Retorno;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MensagensItensTest {

    static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-11-12T19:22:00-03:00");

    static Pausa item(String nome, OffsetDateTime inicio) {
        return new Pausa(1, "m", "c", "ITEM", nome, "DEFAULT", nome, "Pães", "PAUSADO", null, inicio, null, false);
    }

    @Test
    void lojasSeparadasPorLinhaEmBrancoEItensEmLista() {
        List<Pausa> pausados = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            pausados.add(item("Pão " + i, AGORA.minusMinutes(5)));
        }
        Pausa baguete = item("Baguette Tradition", AGORA.minusHours(2).minusMinutes(24));
        String texto = MensagensItens.mensagem(List.of(
                new Mudancas("a", "La Boulangerie 306 sul", pausados, List.of()),
                new Mudancas("b", "La Boulangerie Sudoeste", List.of(), List.of(new Retorno(baguete, AGORA)))
        ), true, SP, AGORA);

        String[] blocos = texto.split("\n\n");
        assertThat(blocos).hasSize(2);
        assertThat(blocos[0]).startsWith("⚠️ *La Boulangerie 306 sul*\n⏸️ *12 itens pausados*:\n• Pão 1\n")
                .endsWith("• Pão 11\n• Pão 12").doesNotContain("e mais");
        assertThat(blocos[1]).isEqualTo(
                "✅ *La Boulangerie Sudoeste*\n▶️ *Item voltou:* Baguette Tradition (ficou 2h24 pausado)");
    }

    @Test
    void resumoDoDiaListaOQueEstaPausadoPorLoja() {
        Pausa velha = item("Baguette", AGORA.minusDays(3));
        Pausa hoje = item("Croissant", AGORA.minusHours(2));
        String t = MensagensItens.resumoDoDia(java.util.Map.of("La Boulangerie 306 sul", List.of(velha, hoje)), SP, AGORA);
        assertThat(t).isEqualTo("☀️ *BOM DIA! RESUMO DOS ITENS PAUSADOS* · 12/11\n\n📊 iFood\n\n"
                + "🥐 *LA BOULANGERIE 306 SUL*\n⏸️ *2 itens* do cardápio estão pausados.\n\n"
                + "👉 Confiram na loja e reativem o que já der! ✅");
    }

    static Pausa itemId(long id, String nome, OffsetDateTime inicio) {
        return new Pausa(id, "m", "c", "ITEM", nome, "DEFAULT", nome, "Lanches", "PAUSADO", null, inicio, null, false);
    }

    static ItensTop.Item top(int pos, String dia, String part) {
        return new ItensTop.Item(pos, "x", 1, null, false, new java.math.BigDecimal(dia), new java.math.BigDecimal(part));
    }

    @Test
    void campeoesPausadosNoFormatoDeAlerta() {
        Pausa sanduiche = itemId(1, "Sanduíche Parma com Brie e Rúcula", AGORA);
        Pausa croissant = itemId(2, "Croissant Francês", AGORA);
        String t = MensagensItens.mensagemCampeoes(new ArrayList<>(List.of(
                new MensagensItens.Campeao("Oliva Café", croissant, top(3, "33.4", "0.05")),
                new MensagensItens.Campeao("Oliva Café", sanduiche, top(2, "36.2", "0.06")))));
        assertThat(t).isEqualTo("""
                🚨⛔ *ATENÇÃO! CAMPEÕES DE VENDA PAUSADOS!* ⛔🚨

                📊 Alerta iFood
                ☕ *OLIVA CAFÉ*
                ⏸️ *2 ITENS FORA DO AR!* 😱

                🥪 *Sanduíche Parma com Brie e Rúcula*
                🥈 2º mais vendido (6% das vendas no iFood)
                💰 Cerca de R$ 36 por dia

                🥐 *Croissant Francês*
                🥉 3º mais vendido (5% das vendas no iFood)
                💰 Cerca de R$ 33 por dia

                📉 Enquanto estiverem pausados, essas vendas não acontecem!

                👉 Confiram agora e bora reativar! 🚀🔥""");
    }

    @Test
    void resumoDoDiaFalaDosCampeoesEContaOsOutros() {
        Pausa sanduiche = itemId(1, "Sanduíche Parma com Brie e Rúcula", AGORA.minusDays(3));
        Pausa croissant = itemId(2, "Croissant Francês", AGORA.minusHours(2));
        Pausa suco = itemId(3, "Suco de Laranja", AGORA.minusHours(1));
        Pausa bolo = itemId(4, "Bolo de Cenoura", AGORA.minusHours(1));
        String t = MensagensItens.resumoDoDia(java.util.Map.of("Oliva Café", List.of(sanduiche, croissant, suco, bolo)),
                java.util.Map.of(1L, new MensagensItens.Campeao("Oliva Café", sanduiche, top(2, "36.2", "0.06")),
                        2L, new MensagensItens.Campeao("Oliva Café", croissant, top(3, "33.4", "0.05"))), SP, AGORA);
        assertThat(t).isEqualTo("""
                ☀️ *BOM DIA! RESUMO DOS ITENS PAUSADOS* · 12/11

                📊 iFood

                ☕ *OLIVA CAFÉ*
                ⛔ *2 CAMPEÕES DE VENDA PAUSADOS!* 😱

                🥪 *Sanduíche Parma com Brie e Rúcula*
                🥈 2º mais vendido (6% das vendas no iFood)
                💰 Cerca de R$ 36 por dia
                ⏰ Pausado desde 09/11

                🥐 *Croissant Francês*
                🥉 3º mais vendido (5% das vendas no iFood)
                💰 Cerca de R$ 33 por dia
                ⏰ Pausado desde 17:22

                📉 Juntos, são 11% das vendas no iFood (cerca de R$ 70 por dia) parados!

                ⏸️ Além disso, *2 itens* do cardápio estão pausados.

                👉 Confiram na loja e bora reativar! 🚀🔥""");
    }

    @Test
    void emojiPeloNomeDoItemEDaLoja() {
        assertThat(MensagensItens.emojiItem("X-Bacon Duplo")).isEqualTo("🍔");
        assertThat(MensagensItens.emojiItem("Coca-Cola Lata")).isEqualTo("🥤");
        assertThat(MensagensItens.emojiItem("Chocolate Quente")).isEqualTo("🍫");
        assertThat(MensagensItens.emojiItem("Coisa sem nome conhecido")).isEqualTo("🍽️");
        assertThat(MensagensItens.emojiLoja("Pizzaria Nova Toscana")).isEqualTo("🍕");
        assertThat(MensagensItens.emojiLoja("Loja X")).isEqualTo("🏪");
    }
}
