package com.precificacao.precificacao.externo;

import com.precificacao.precificacao.externo.ItensDoRelatorio.Pedido;
import com.precificacao.precificacao.externo.ItensDoRelatorio.Valores;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pedido concluído no relatório que o iFood cancelou depois (o Analytics já tira do faturamento). */
class ConciliarCanceladosTest {

    static BigDecimal n(String v) {
        return new BigDecimal(v);
    }

    static Pedido p(String itens, String taxa, String desconto, String liquido) {
        return new Pedido(n(itens).add(n(taxa)).subtract(n(desconto)), n(itens), n(taxa), n(liquido));
    }

    @Test
    void tiraDosItensSemContarComoCanceladoPago() {
        // itens 18,90 sem taxa e R$ 2,83 de desconto da loja: GMV 16,07, que o Analytics deu como cancelado
        List<Pedido> pedidos = List.of(p("33.90", "6.99", "5", "22.51"), p("18.90", "0", "2.83", "13.72"),
                p("65.80", "10.99", "10", "43.47"));
        Valores v = new Valores(n("118.60"), n("17.98"), 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, pedidos);

        Valores r = ItensDoRelatorio.conciliar(v, 1, n("16.07"));

        assertThat(r.itens()).isEqualByComparingTo("99.70");
        assertThat(r.taxaEntrega()).isEqualByComparingTo("17.98");
        assertThat(r.canceladosPagos()).isZero();
    }

    @Test
    void canceladoPagoPeloMotivoDoPortal() {
        assertThat(ItensDoRelatorio.reembolsoParaLoja(
                "O cancelamento deste pedido foi analisado e o reembolso já foi aprovado para sua loja")).isTrue();
        assertThat(ItensDoRelatorio.reembolsoParaLoja("O iFood proativamente reembolsou sua loja")).isTrue();
        assertThat(ItensDoRelatorio.reembolsoParaLoja("Um ou mais itens não foram entregues e o pedido foi cancelado")).isFalse();
        assertThat(ItensDoRelatorio.reembolsoParaLoja("Este pedido foi cancelado pela sua loja")).isFalse();
        assertThat(ItensDoRelatorio.reembolsoParaLoja("N/A")).isFalse();
        assertThat(ItensDoRelatorio.reembolsoParaLoja(null)).isFalse();
    }

    @Test
    void semDiferencaFicaComoEsta() {
        List<Pedido> pedidos = List.of(p("33.90", "6.99", "5", "22.51"));
        Valores v = new Valores(n("33.90"), n("6.99"), 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, pedidos);

        assertThat(ItensDoRelatorio.conciliar(v, 0, BigDecimal.ZERO)).isSameAs(v);
        // o cancelado do Analytics já é um cancelado do relatório
        Valores comCancelado = new Valores(n("33.90"), n("6.99"), 0, BigDecimal.ZERO, 1, n("20.00"), pedidos);
        assertThat(ItensDoRelatorio.conciliar(comCancelado, 1, n("20.00"))).isSameAs(comCancelado);
    }

    @Test
    void semPedidoQueBataNaoMexe() {
        List<Pedido> pedidos = List.of(p("33.90", "6.99", "5", "22.51"));
        Valores v = new Valores(n("33.90"), n("6.99"), 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, pedidos);

        assertThat(ItensDoRelatorio.conciliar(v, 1, n("50.00"))).isSameAs(v);
    }

    @Test
    void naoPagoSaiDosItensMasNaoEntraNosPagos() {
        List<Pedido> pedidos = List.of(p("18.99", "4.99", "5", "-3.00"), p("40.00", "5", "0", "30"));
        Valores v = new Valores(n("58.99"), n("9.99"), 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, pedidos);

        Valores r = ItensDoRelatorio.conciliar(v, 1, n("18.98"));

        assertThat(r.itens()).isEqualByComparingTo("40.00");
        assertThat(r.taxaEntrega()).isEqualByComparingTo("5");
        assertThat(r.canceladosPagos()).isZero();
    }
}
