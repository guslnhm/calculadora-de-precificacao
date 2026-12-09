package com.precificacao.precificacao.ifood.financeiro;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Lançamentos somados por dia: cada um conta uma vez só, venha do detalhe antigo ou de uma busca repetida. */
@SpringBootTest
class EventosPorDiaTest {

    static final String M = "evdia-loja";

    @Autowired JdbcTemplate jdbc;
    @Autowired FinanceiroIfoodRepository repo;

    @BeforeEach
    void limpar() {
        jdbc.update("DELETE FROM ifood_fin_evento WHERE merchant_id = ?", M);
        jdbc.update("DELETE FROM ifood_fin_evento_dia WHERE merchant_id = ?", M);
        jdbc.update("DELETE FROM ifood_fin_evento_visto WHERE hash IN (hashtextextended(? || ':a', 0), hashtextextended(? || ':b', 0),"
                + " hashtextextended(? || ':c', 0))", M, M, M);
    }

    private static LeitorFinanceiro.Evento ev(String chave, String nome, String valor, OffsetDateTime ref) {
        LocalDate p = ref.toLocalDate().minusDays(ref.getDayOfWeek().getValue() - 1L);
        return new LeitorFinanceiro.Evento(chave, nome, "desc " + nome, "g", "2026-12", p, p.plusDays(6), "ORDER", "o1",
                ref, true, new BigDecimal(valor), null, null, null, null, null);
    }

    @Test
    void contaUmaVezSo() {
        OffsetDateTime ontem = OffsetDateTime.now(ZoneOffset.of("-03:00")).minusDays(1).withHour(20);
        LocalDate dia = ontem.toLocalDate();
        // detalhe antigo (antes da compactação), já na tabela de detalhe
        jdbc.update("""
                INSERT INTO ifood_fin_evento (merchant_id, chave, nome, descricao, periodo_inicio, periodo_fim, ref_data,
                    impacto, valor, atualizado_em) VALUES (?, 'a', 'ORDER_PAYMENT', 'desc ORDER_PAYMENT', ?, ?, ?, TRUE, 100, now())""",
                M, dia, dia, ontem);
        assertThat(repo.somarDetalhe(dia, dia)).isEqualTo(1);
        assertThat(repo.somarDetalhe(dia, dia)).isZero(); // de novo: nada novo

        // a busca traz o mesmo lançamento (a) e um novo (b), duas vezes
        List<LeitorFinanceiro.Evento> busca = List.of(ev("a", "ORDER_PAYMENT", "100", ontem), ev("b", "ORDER_COMMISSION", "-12", ontem));
        repo.salvarEventos(M, busca);
        repo.salvarEventos(M, busca);

        BigDecimal pagamento = jdbc.queryForObject("SELECT sum(valor) FROM ifood_fin_evento_dia WHERE merchant_id = ? AND nome = 'ORDER_PAYMENT'",
                BigDecimal.class, M);
        BigDecimal comissao = jdbc.queryForObject("SELECT sum(valor) FROM ifood_fin_evento_dia WHERE merchant_id = ? AND nome = 'ORDER_COMMISSION'",
                BigDecimal.class, M);
        assertThat(pagamento).isEqualByComparingTo("100");
        assertThat(comissao).isEqualByComparingTo("-12");
        // recente: o detalhe também fica
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ifood_fin_evento WHERE merchant_id = ?", Integer.class, M)).isEqualTo(2);
    }

    @Test
    void antigoSoNaSoma() {
        OffsetDateTime velho = OffsetDateTime.now(ZoneOffset.of("-03:00")).minusDays(200);
        repo.salvarEventos(M, List.of(ev("c", "ORDER_PAYMENT", "50", velho)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ifood_fin_evento WHERE merchant_id = ?", Integer.class, M)).isZero();
        assertThat(jdbc.queryForObject("SELECT sum(valor) FROM ifood_fin_evento_dia WHERE merchant_id = ?", BigDecimal.class, M))
                .isEqualByComparingTo("50");
    }
}
