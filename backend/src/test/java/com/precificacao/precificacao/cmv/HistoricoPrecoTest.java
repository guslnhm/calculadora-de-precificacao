package com.precificacao.precificacao.cmv;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** O histórico guarda o preço de cada momento: CMV % da época, e mudança de preço vira linha. */
@SpringBootTest
class HistoricoPrecoTest {

    @Autowired CmvService cmv;
    @Autowired JdbcTemplate jdbc;

    @Test
    void cmvPercentualDaEpoca() {
        Long loja = jdbc.queryForObject("INSERT INTO lojas (nome, ativo, criado_em, atualizado_em) VALUES ('Histórico preço', true, now(), now()) RETURNING id", Long.class);
        long item = cmv.novoItem(loja, "Poke Salmão", new BigDecimal("15.40"), new BigDecimal("44.90"));
        cmv.salvarCmv(item, new BigDecimal("16.90"));
        // preço muda por qualquer caminho (aqui, direto no banco, como o reajuste faz)
        jdbc.update("UPDATE itens SET preco_venda_atual_ifood = 47.90 WHERE id = ?", item);
        jdbc.update("UPDATE itens SET preco_venda_atual_ifood = 47.90, nome_item = 'Poke Salmão' WHERE id = ?", item); // mesmo preço: nada
        cmv.salvarCmv(item, new BigDecimal("18.20"));

        List<CmvHistorico.Mudanca> h = cmv.historico(item);
        assertThat(h).extracting(CmvHistorico.Mudanca::fonte)
                .containsExactly(CmvHistorico.MANUAL, CmvHistorico.PRECO, CmvHistorico.MANUAL, CmvHistorico.CADASTRO);
        assertThat(h.get(0).preco()).isEqualByComparingTo("47.90");   // CMV 18,20 com o preço novo
        assertThat(h.get(1).precoAnterior()).isEqualByComparingTo("44.90");
        assertThat(h.get(1).cmv()).isEqualByComparingTo("16.90");      // o CMV daquele momento
        assertThat(h.get(2).preco()).isEqualByComparingTo("44.90");    // CMV 16,90 com o preço da época
    }
}
