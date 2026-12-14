package com.precificacao.precificacao.ifood.financeiro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Casos tirados de vendas reais conferidas contra a página do Super no Portal do Parceiro (sem dados de cliente). */
class SuperVendaTest {

    private static final ObjectMapper M = new ObjectMapper();
    private static final Instant T0 = Instant.parse("2026-11-04T23:00:00Z");

    /** Monta a venda. Passos: "CODIGO@minuto", REFUND como "RF:categoria:tipo:codigo@minuto". */
    private static JsonNode venda(String status, String... passos) {
        ObjectNode v = M.createObjectNode();
        v.put("currentStatus", status);
        ArrayNode ev = v.putArray("orderEvents");
        for (String p : passos) {
            String[] a = p.split("@");
            ObjectNode e = ev.addObject();
            e.put("createdAt", T0.plusSeconds(Long.parseLong(a[1]) * 60).toString());
            if (a[0].startsWith("RF:")) {
                String[] r = a[0].split(":", -1);
                e.put("fullCode", "REFUND");
                ObjectNode md = e.putObject("metadata");
                md.putObject("refund").put("category", r[1]).put("amount", 10);
                if (!r[2].isEmpty()) {
                    md.putObject("payout").put("category", r[1]).put("type", r[2]).put("amount", 10);
                }
                if (!r[3].isEmpty()) {
                    md.put("cancelCode", r[3]);
                }
            } else {
                e.put("fullCode", a[0]);
            }
        }
        return v;
    }

    @Test
    void loja_cancelou_antes_da_entrega_sem_ressarcimento_conta() {
        var c = SuperVenda.classificar(venda("CANCELLED", "CANCEL@0", "CANCELLED@0",
                "RF:NO_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::503@0"));
        assertThat(c.cancelamento()).isTrue();
        assertThat(c.chamado()).isFalse();
        assertThat(c.codigo()).isEqualTo("503");
    }

    @Test
    void nao_confirmado_e_loja_fechada_contam_golpe_e_falta_de_entregador_nao() {
        assertThat(SuperVenda.classificar(venda("CANCELLED", "RF:NO_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::902@0"))
                .cancelamento()).isTrue();
        assertThat(SuperVenda.classificar(venda("CANCELLED", "RF:NO_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::605@0"))
                .cancelamento()).isTrue();
        assertThat(SuperVenda.classificar(venda("CANCELLED", "RF:NO_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::523@0"))
                .conta()).isFalse();
        assertThat(SuperVenda.classificar(venda("CANCELLED", "RF:NO_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::507@0"))
                .conta()).isFalse();
        // cliente desistiu antes da entrega: não é da loja
        assertThat(SuperVenda.classificar(venda("CANCELLED", "RF:NO_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::407@0"))
                .conta()).isFalse();
    }

    @Test
    void ressarcida_pelo_ifood_nao_conta() {
        assertThat(SuperVenda.classificar(venda("CANCELLED", "RF:FULL_REFUND_MERCHANT:CREDIT:@0", "RF:FULL_REFUND::411@0"))
                .conta()).isFalse();
    }

    @Test
    void reembolso_parcial_sem_acordo_conta_como_cancelamento_e_chamado() {
        // pedido 5836 da Bravo 103 Sul: acordo falhou, cancelamento à parte 3 minutos depois
        var c = SuperVenda.classificar(venda("CONCLUDED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "CANCEL@4",
                "HANDSHAKE_DISPUTE@4", "HANDSHAKE_DISPUTE@5", "HANDSHAKE_SETTLEMENT@5", "CANCELLATION_FAILED@5",
                "HANDSHAKE_SETTLEMENT@7", "CANCEL@10", "RF:PARTIAL_REFUND:DEBIT:419@10"));
        assertThat(c.cancelamento()).isTrue();
        assertThat(c.chamado()).isTrue();
        assertThat(c.entregue()).isTrue();
    }

    @Test
    void reembolso_parcial_com_acordo_aceito_nao_conta() {
        // cliente aceitou o acordo: reembolso sai junto com o acordo
        var c = SuperVenda.classificar(venda("CONCLUDED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "CANCEL@4",
                "HANDSHAKE_DISPUTE@4", "HANDSHAKE_SETTLEMENT@8", "RF:PARTIAL_REFUND:DEBIT:419@8"));
        assertThat(c.conta()).isFalse();
    }

    @Test
    void itens_errados_cancelado_inteiro_sem_acordo_conta() {
        var c = SuperVenda.classificar(venda("CANCELLED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "HANDSHAKE_DISPUTE@10",
                "HANDSHAKE_SETTLEMENT@11", "CANCEL@33", "CANCELLED@33", "RF:NO_REFUND_MERCHANT:CREDIT:@33",
                "RF:FULL_REFUND::412@33"));
        assertThat(c.cancelamento()).isTrue();
    }

    @Test
    void itens_errados_com_acordo_na_hora_nao_conta() {
        var c = SuperVenda.classificar(venda("CANCELLED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "HANDSHAKE_DISPUTE@9",
                "HANDSHAKE_SETTLEMENT@9", "CANCEL@9", "CANCELLED@9", "RF:NO_REFUND_MERCHANT:CREDIT:@9",
                "RF:FULL_REFUND::412@9"));
        assertThat(c.conta()).isFalse();
    }

    @Test
    void pacote_violado_e_so_chamado() {
        var c = SuperVenda.classificar(venda("CANCELLED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "CANCEL@3",
                "HANDSHAKE_DISPUTE@3", "HANDSHAKE_SETTLEMENT@13", "CANCELLATION_FAILED@13", "CANCEL@17", "CANCELLED@17",
                "RF:NO_REFUND_MERCHANT:CREDIT:@17", "RF:FULL_REFUND::417@17"));
        assertThat(c.cancelamento()).isFalse();
        assertThat(c.chamado()).isTrue();
    }

    @Test
    void novo_acordo_no_fim_nao_conta() {
        var c = SuperVenda.classificar(venda("CONCLUDED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "HANDSHAKE_DISPUTE@0",
                "HANDSHAKE_SETTLEMENT@10", "CANCEL@31", "HANDSHAKE_DISPUTE@31", "HANDSHAKE_SETTLEMENT@32",
                "RF:PARTIAL_REFUND:DEBIT:419@32"));
        assertThat(c.cancelamento()).isFalse();
    }

    @Test
    void venda_sem_reembolso_nao_conta() {
        assertThat(SuperVenda.classificar(venda("CONCLUDED", "DELIVERY_DROP_CODE_VALIDATION_SUCCESS@0", "CONCLUDED@1"))
                .conta()).isFalse();
        assertThat(SuperVenda.classificar(null).conta()).isFalse();
    }
}
