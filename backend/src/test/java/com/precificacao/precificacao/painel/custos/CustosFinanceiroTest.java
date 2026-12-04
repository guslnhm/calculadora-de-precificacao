package com.precificacao.precificacao.painel.custos;

import com.precificacao.precificacao.painel.FonteFinanceiro.Grupo;
import com.precificacao.precificacao.painel.FonteFinanceiro.Resumo;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CustosFinanceiroTest {

    private static BigDecimal b(String v) {
        return new BigDecimal(v);
    }

    @Test
    void classificaOsLancamentosDoIfood() {
        assertThat(CustosService.classificar("ORDER_COMMISSION", "EXCLUSIVITY_COMMISSION", true).tipo())
                .isEqualTo(CustosService.Tipo.FIXO);
        assertThat(CustosService.classificar("TAKEOUT_COMMISSION", "TAKEOUT_COMMISSION", true).chave()).isEqualTo("comissao");
        assertThat(CustosService.classificar("PAYMENT_TRANSACTION_FEE", "", true).chave()).isEqualTo("taxaTransacao");
        assertThat(CustosService.classificar("STORE_SUBSIDY", "STORE_SUBSIDY_TARGET_CART", false).chave()).isEqualTo("cupomLoja");
        assertThat(CustosService.classificar("STORE_SUBSIDY", "STORE_SUBSIDY_TARGET_ITEM", false).tipo())
                .isEqualTo(CustosService.Tipo.VARIAVEL);
        assertThat(CustosService.classificar("Cobrança Pacote Anúncios", "pacote", true).chave()).isEqualTo("anuncios");
        assertThat(CustosService.classificar("ORDER_PAYMENT", "", true).tipo()).isEqualTo(CustosService.Tipo.VENDA);
        assertThat(CustosService.classificar("STORE_REFUND", "STORE_REFUND", true).tipo()).isEqualTo(CustosService.Tipo.OUTRO);
    }

    @Test
    void vendasMenosCustosMaisAjustesDaOQueFicaComALoja() {
        Map<String, Resumo> r = Map.of("m", new Resumo(b("112"), b("91"), BigDecimal.ZERO));
        List<Grupo> g = List.of(
                new Grupo("ORDER_PAYMENT", "", true, b("100")),
                new Grupo("IFOOD_SUBSIDY", "IFOOD_SUBSIDY_TARGET_ITEM", true, b("10")),
                new Grupo("DELIVERY_FEE_IFOOD", "", true, b("-5")),
                new Grupo("SERVICE_FEE", "", true, b("-1")),
                new Grupo("STORE_SUBSIDY", "STORE_SUBSIDY_TARGET_ITEM", false, b("-8")),
                new Grupo("ORDER_COMMISSION", "EXCLUSIVITY_COMMISSION", true, b("-12")),
                new Grupo("PAYMENT_TRANSACTION_FEE", "", true, b("-3")),
                new Grupo("STORE_REFUND", "STORE_REFUND", true, b("2")));
        CustosService.Custos c = new CustosService(null, null).doFinanceiro(r, g, LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30), List.of());
        assertThat(c.fonte()).isEqualTo("FINANCEIRO");
        assertThat(c.totalPlataforma()).isEqualByComparingTo("15");
        assertThat(c.totalMarketing()).isEqualByComparingTo("8");
        assertThat(c.totalOutros()).isEqualByComparingTo("2");
        assertThat(c.faturamentoItens().subtract(c.totalPlataforma()).subtract(c.totalMarketing()).add(c.totalOutros()))
                .isEqualByComparingTo(c.ficaComALoja());
        assertThat(c.promocoesIfood()).isEqualByComparingTo("10");
    }
}
