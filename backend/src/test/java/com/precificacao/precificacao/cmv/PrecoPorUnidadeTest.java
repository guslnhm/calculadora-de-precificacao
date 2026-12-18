package com.precificacao.precificacao.cmv;

import com.precificacao.precificacao.cardapio.CardapioModelos.Cardapio;
import com.precificacao.precificacao.cardapio.CardapioModelos.Catalogo;
import com.precificacao.precificacao.cardapio.CardapioModelos.Categoria;
import com.precificacao.precificacao.cardapio.CardapioModelos.Item;
import com.precificacao.precificacao.cardapio.CardapioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Loja com duas unidades: o custo é da loja, o preço é de cada unidade. */
@SpringBootTest
class PrecoPorUnidadeTest {

    @Autowired CmvImportacao importacao;
    @Autowired CmvService cmv;
    @Autowired CardapioRepository cardapios;
    @Autowired JdbcTemplate jdbc;

    static Item item(String id, String nome, String preco) {
        return new Item(id, null, nome, null, null, null, "AVAILABLE", new BigDecimal(preco), null, null, 0, List.of());
    }

    static Cardapio cardapio(String m, Item... itens) {
        return new Cardapio(m, OffsetDateTime.now(), List.of(new Catalogo("cat-" + m, "DEFAULT", "AVAILABLE",
                List.of(new Categoria("k-" + m, "Pizzas", "AVAILABLE", 0, List.of(itens))))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void importaJuntandoAsUnidadesEAvisaPorUnidade() {
        String a = "bertolo-napoletana", b = "bertolo-asa-norte";
        Long loja = jdbc.queryForObject("""
                INSERT INTO lojas (nome, ativo, criado_em, atualizado_em, percentual_imposto, percentual_taxa_ifood)
                VALUES ('Casa Teste', true, now(), now(), 6, 23) RETURNING id""", Long.class);
        jdbc.update("INSERT INTO ifood_merchant (merchant_id, nome, ativo) VALUES (?, 'Casa Teste - Pizzaria Napoletana', true) ON CONFLICT DO NOTHING", a);
        jdbc.update("INSERT INTO ifood_merchant (merchant_id, nome, ativo) VALUES (?, 'Casa Teste Pizzaria - Asa Norte', true) ON CONFLICT DO NOTHING", b);
        jdbc.update("INSERT INTO loja_ifood (loja_id, merchant_id, ativo, principal) VALUES (?, ?, true, true)", loja, a);
        jdbc.update("INSERT INTO loja_ifood (loja_id, merchant_id, ativo, principal) VALUES (?, ?, true, false)", loja, b);
        cardapios.salvarCardapio(cardapio(a, item("a1", "Margherita", "70.00"), item("a2", "Calabresa média", "85.89"),
                item("a3", "La Dolce Banana", "120.00")));
        cardapios.salvarCardapio(cardapio(b, item("b1", "Margherita", "70.00"), item("b2", "Calabresa Média", "71.92"),
                item("b3", "Calabresa Grande", "99.00")));

        CmvImportacao.Previa pv = importacao.previa(loja);
        assertThat(pv.podeImportar()).isTrue();
        assertThat(pv.resumo()).containsEntry("comunsIguais", 1).containsEntry("comunsDiferentes", 1);
        assertThat((Map<String, Integer>) pv.resumo().get("exclusivos"))
                .containsEntry("Pizzaria Napoletana", 1).containsEntry("Asa Norte", 1);

        int n = importacao.importar(loja, pv.itens().stream().map(CmvImportacao.ItemImportar::chave).toList(), "teste");
        assertThat(n).isEqualTo(4);   // Margherita e Calabresa média viram um item só cada

        CmvService.LojaCmv l = cmv.loja(loja);
        CmvService.ItemCmv calabresa = l.itens().stream().filter(i -> i.nome().startsWith("Calabresa m")).findFirst().orElseThrow();
        assertThat(calabresa.vendidoEm()).isEqualTo(2);
        assertThat(calabresa.unidades()).extracting(CmvService.UnidadePreco::preco)
                .usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("85.89"), new BigDecimal("71.92"));
        assertThat(calabresa.alertaPreco()).isNull();
        CmvService.ItemCmv grande = l.itens().stream().filter(i -> i.nome().equals("Calabresa Grande")).findFirst().orElseThrow();
        assertThat(grande.vendidoEm()).isEqualTo(1);
        assertThat(grande.precoIfood()).isEqualByComparingTo("99.00");   // a principal não vende: referência = Asa Norte

        // o CMV é um só para as duas unidades; o CMV % sai por unidade
        long idCalabresa = calabresa.id();
        cmv.salvarCmv(idCalabresa, new BigDecimal("25.00"));
        CmvService.ItemCmv comCusto = cmv.loja(loja).itens().stream().filter(i -> i.id() == idCalabresa).findFirst().orElseThrow();
        assertThat(comCusto.unidades()).extracting(CmvService.UnidadePreco::cmvPercentual)
                .usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("29.1"), new BigDecimal("34.8"));

        // preço muda só na Asa Norte: alerta só lá; Atualizar naquela unidade resolve
        cardapios.salvarCardapio(cardapio(b, item("b1", "Margherita", "70.00"), item("b2", "Calabresa Média", "74.90"),
                item("b3", "Calabresa Grande", "99.00")));
        CmvService.LojaCmv l2 = cmv.loja(loja);
        assertThat(l2.resumo()).containsEntry("precoMudou", 1L);
        assertThat((Map<String, Integer>) l2.resumo().get("alertasPorUnidade")).containsOnlyKeys("Asa Norte");
        assertThat(cmv.atualizarPrecos(loja, null, b)).isEqualTo(1);
        assertThat(cmv.loja(loja).resumo()).containsEntry("precoMudou", 0L);
    }
}
