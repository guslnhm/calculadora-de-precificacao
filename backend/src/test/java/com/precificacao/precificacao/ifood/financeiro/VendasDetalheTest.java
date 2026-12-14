package com.precificacao.precificacao.ifood.financeiro;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Conta do custo pedido a pedido (aba Ontem), com o SQL de verdade. */
@SpringBootTest
class VendasDetalheTest {

    static final String M = "detalhe-loja";

    @Autowired JdbcTemplate jdbc;
    @Autowired FinanceiroIfoodRepository repo;

    @Test
    void valeRefeicaoRecebidoPelaLoja() {
        jdbc.update("DELETE FROM ifood_fin_venda WHERE merchant_id = ?", M);
        // pedido 6444 da Sobradinho (10/12): vale-refeição recebido pela loja; o iFood cobra -15,80 no saldo
        jdbc.update("""
                INSERT INTO ifood_fin_venda (merchant_id, sale_id, short_id, criado_em, dia, status, tipo_entrega, itens,
                  taxa_entrega, taxa_servico, beneficio_ifood, beneficio_loja, beneficio_outros, comissao, taxa_pagamento,
                  saldo, pagamento, responsavel, json)
                VALUES (?, 's1', '6444', '2026-12-10T15:00:00-03:00', '2026-12-10', 'CONCLUDED', 'FULL_SERVICE_COMPLETE_AREA',
                  58.90, 11.98, -1.05, 5.76, 20, 0, -8.56, 0, -15.80, 'MEAL_VOUCHER (ONLINE)', 'MERCHANT',
                  '{"orderEvents":[{"fullCode":"FINANCIAL_BILLED_ORDER_ENTRY","metadata":{"entries":[{"triggerEventName":"ORDER_CONCLUDED",
                   "financialEntryName":"ORDER_COMMISSION","amount":-8.56,"feePercentage":"19.5","feeBaseValue":"43.9"}]}},
                   {"fullCode":"CONFIRMED"}]}')""", M);
        List<FinanceiroIfoodRepository.VendaDetalhe> vs = repo.vendasDetalhe(List.of(M), LocalDate.parse("2026-12-10"));
        assertThat(vs).hasSize(1);
        assertThat(vs.get(0).entregaIfood()).isTrue();
        assertThat(vs.get(0).recebido()).isEqualByComparingTo("46.17");
        assertThat(vs.get(0).repasse()).isEqualByComparingTo("30.37");
        assertThat(vs.get(0).comissaoPct()).isEqualByComparingTo("19.5");
        assertThat(vs.get(0).comissaoBase()).isEqualByComparingTo("43.9");
        assertThat(vs.get(0).taxaPagamentoPct()).isNull();
    }
}
