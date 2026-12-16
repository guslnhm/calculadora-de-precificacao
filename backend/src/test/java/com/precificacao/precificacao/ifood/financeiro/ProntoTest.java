package com.precificacao.precificacao.ifood.financeiro;

import com.precificacao.precificacao.painel.PainelRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** % de conclusão: pedido marcado como pronto (READY_TO_DELIVER) entre os concluídos. */
@SpringBootTest
class ProntoTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired FinanceiroIfoodRepository fin;
    @Autowired PainelRepository painel;

    @Test
    void lePeloEvento() {
        assertThat(FinanceiroIfoodRepository.pronto("{\"orderEvents\":[{\"fullCode\":\"READY_TO_DELIVER\"}]}")).isTrue();
        assertThat(FinanceiroIfoodRepository.pronto("{\"orderEvents\":[{\"fullCode\":\"CONCLUDED\"}]}")).isFalse();
        assertThat(FinanceiroIfoodRepository.pronto(null)).isNull();
    }

    @Test
    void contaConcluidosEPreencheAntigas() {
        String m = "pronto-teste";
        jdbc.update("DELETE FROM ifood_fin_venda WHERE merchant_id = ?", m);
        LocalDate dia = LocalDate.of(2026, 12, 10);
        String com = "{\"orderEvents\":[{\"fullCode\":\"READY_TO_DELIVER\"}]}", sem = "{\"orderEvents\":[]}";
        Object[][] vendas = {{"s1", "CONCLUDED", com}, {"s2", "CONCLUDED", com}, {"s3", "CONCLUDED", sem},
                {"s4", "CANCELLED", com}, {"s5", "CONCLUDED", null}};
        for (Object[] v : vendas) {
            jdbc.update("INSERT INTO ifood_fin_venda (merchant_id, sale_id, dia, status, json) VALUES (?,?,?,?,?)",
                    m, v[0], java.sql.Date.valueOf(dia), v[1], v[2]);
        }
        while (fin.preencherProntos(2) > 0) {
            // em lotes
        }
        Map<String, int[]> r = painel.prontos(List.of(m), dia, dia);
        assertThat(r.get(m)).containsExactly(3, 2);   // 3 concluídas com o dado, 2 marcadas como pronto
        jdbc.update("DELETE FROM ifood_fin_venda WHERE merchant_id = ?", m);
    }
}
