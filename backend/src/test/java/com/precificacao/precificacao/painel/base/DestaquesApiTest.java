package com.precificacao.precificacao.painel.base;

import com.precificacao.precificacao.ifood.financeiro.FinanceiroIfoodRepository.VendaDia;
import com.precificacao.precificacao.painel.PainelRepository.LinhaDia;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DestaquesApiTest {

    private static VendaDia venda(String m, String status, String entrega, String pag, String resp, String itens,
                                  String taxaEntrega, String servico, String bIfood, String bLoja, String saldo) {
        return new VendaDia(m, status, entrega, pag, resp, new BigDecimal(itens), new BigDecimal(taxaEntrega),
                new BigDecimal(servico), new BigDecimal(bIfood), new BigDecimal(bLoja), BigDecimal.ZERO,
                saldo == null ? null : new BigDecimal(saldo));
    }

    @Test
    void custoPorLojaComEntregaIfoodPropriaENaEntrega() {
        List<VendaDia> vendas = List.of(
                // entrega do iFood, pago online: bruto = itens; repasse = saldo
                venda("a", "CONCLUDED", "FULL_SERVICE_COMPLETE_AREA", "PIX (ONLINE)", "IFOOD", "100", "10", "-1", "0", "0", "70"),
                // entrega própria, pago na entrega à loja: bruto = itens + entrega; repasse = pago pelo cliente + saldo
                venda("a", "CONCLUDED", "SELF_DELIVERY", "CASH (OFFLINE)", "MERCHANT", "100", "10", "-2", "0", "5", "-15"),
                // cancelada que o iFood ainda paga: só repasse
                venda("a", "CANCELLED", "FULL_SERVICE_COMPLETE_AREA", "PIX (ONLINE)", "IFOOD", "50", "0", "0", "0", "0", "20"),
                // sem saldo ainda: conta pedido, mas não valor
                venda("a", "CONCLUDED", null, "PIX (ONLINE)", "IFOOD", "40", "0", "0", "0", "0", null));
        Destaques.Custo c = DestaquesApi.custos(vendas, Map.of("a", "Loja A")).get(0);
        assertThat(c.loja()).isEqualTo("Loja A");
        assertThat(c.pedidos()).isEqualTo(3);
        assertThat(c.comValor()).isEqualTo(2);
        assertThat(c.bruto()).isEqualByComparingTo("210");
        // 70 + (100 + 10 + 2 − 5 − 15) + 20 = 182
        assertThat(c.repasse()).isEqualByComparingTo("182");
        assertThat(c.custo()).isEqualByComparingTo("0.1333");
    }

    @Test
    void valeRefeicaoOnlineRecebidoPelaLoja() {
        // pedido 6444 da Sobradinho (10/12): vale-refeição "ONLINE" mas recebido pela loja; o iFood cobra -15,80
        VendaDia v = venda("a", "CONCLUDED", "FULL_SERVICE_COMPLETE_AREA", "MEAL_VOUCHER (ONLINE)", "MERCHANT",
                "58.90", "11.98", "-1.05", "5.76", "20", "-15.80");
        Destaques.Custo c = DestaquesApi.custos(List.of(v), Map.of("a", "Loja A")).get(0);
        // cliente pagou 58,90 + 11,98 + 1,05 − 5,76 − 20 = 46,17 à loja; repasse = 46,17 − 15,80 = 30,37
        assertThat(c.repasse()).isEqualByComparingTo("30.37");
    }

    private static LinhaDia dia(String m, LocalDate d, int ped, String gmv) {
        return new LinhaDia(m, d, ped, 0, new BigDecimal(gmv), BigDecimal.ZERO, null, null, null, null, null);
    }

    @Test
    void recordesHistoricoEJanela() {
        LocalDate hoje = LocalDate.of(2026, 12, 7);
        List<LinhaDia> linhas = new ArrayList<>();
        for (int i = 1; i <= 100; i++) {
            // velho recorde de faturamento há 80 dias (fora da janela de 30 dias desde a alteração)
            linhas.add(dia("a", hoje.minusDays(i), 20, i == 80 ? "5000" : "1000"));
        }
        linhas.add(dia("a", hoje, 22, "2000"));
        LocalDate alteracao = hoje.minusDays(30);
        List<Destaques.Recorde> rs = DestaquesApi.recordes(linhas, hoje, Map.of("a", alteracao), Map.of("a", "Loja A"));
        // pedidos (22 > 20): histórico; faturamento: só desde a alteração (5000 ainda é o histórico)
        assertThat(rs).extracting(Destaques.Recorde::metrica, Destaques.Recorde::historico)
                .contains(org.assertj.core.groups.Tuple.tuple("PEDIDOS", true),
                        org.assertj.core.groups.Tuple.tuple("FATURAMENTO", false));
        Destaques.Recorde fat = rs.stream().filter(r -> r.metrica().equals("FATURAMENTO")).findFirst().orElseThrow();
        assertThat(fat.alteracao()).isEqualTo(alteracao);
        assertThat(fat.anterior()).isEqualByComparingTo("1000");
        // ticket 2000/22 = 90,91 > 50 em tudo menos no dia de 5000/20 = 250: só na janela
        assertThat(rs).extracting(Destaques.Recorde::metrica, Destaques.Recorde::historico)
                .contains(org.assertj.core.groups.Tuple.tuple("TICKET", false));
    }

    @Test
    void poucoHistoricoNaoViraRecorde() {
        LocalDate hoje = LocalDate.of(2026, 12, 7);
        List<LinhaDia> linhas = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            linhas.add(dia("a", hoje.minusDays(i), 5, "100"));
        }
        linhas.add(dia("a", hoje, 50, "5000"));
        assertThat(DestaquesApi.recordes(linhas, hoje, Map.of(), Map.of())).isEmpty();
    }

    @Test
    void vendasChegaram() {
        assertThat(DestaquesService.chegaram(9, 0)).isFalse();
        assertThat(DestaquesService.chegaram(40, 100)).isFalse();
        assertThat(DestaquesService.chegaram(50, 100)).isTrue();
    }
}
