package com.precificacao.precificacao.painel.selosuper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.precificacao.precificacao.painel.selosuper.SeloSuperRegras.Farol;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SeloSuperTest {

    @Test
    void atualizacaoTodoDia10() {
        assertThat(SeloSuperRegras.proximaAtualizacao(LocalDate.of(2026, 12, 7))).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(SeloSuperRegras.proximaAtualizacao(LocalDate.of(2026, 12, 10))).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(SeloSuperRegras.proximaAtualizacao(LocalDate.of(2026, 12, 11))).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(SeloSuperRegras.competenciaVigente(LocalDate.of(2026, 12, 7))).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(SeloSuperRegras.competenciaVigente(LocalDate.of(2026, 12, 10))).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(SeloSuperRegras.competenciaVigente(LocalDate.of(2027, 1, 3))).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void faroisDosCriterios() {
        assertThat(SeloSuperRegras.minimo(179, 180)).isEqualTo(Farol.VERMELHO);
        assertThat(SeloSuperRegras.minimo(180, 180)).isEqualTo(Farol.AMARELO);
        assertThat(SeloSuperRegras.minimo(198, 180)).isEqualTo(Farol.VERDE);
        assertThat(SeloSuperRegras.minimo(null, 180)).isEqualTo(Farol.SEM_DADO);
        assertThat(SeloSuperRegras.nota(new BigDecimal("4.69"))).isEqualTo(Farol.VERMELHO);
        assertThat(SeloSuperRegras.nota(new BigDecimal("4.75"))).isEqualTo(Farol.AMARELO);
        assertThat(SeloSuperRegras.nota(new BigDecimal("4.8"))).isEqualTo(Farol.VERDE);
        BigDecimal lim = SeloSuperRegras.MAX_CANCELAMENTO;
        assertThat(SeloSuperRegras.maximo(new BigDecimal("0.0101"), lim)).isEqualTo(Farol.VERMELHO);
        assertThat(SeloSuperRegras.maximo(new BigDecimal("0.01"), lim)).isEqualTo(Farol.AMARELO);
        assertThat(SeloSuperRegras.maximo(new BigDecimal("0.008"), lim)).isEqualTo(Farol.VERDE);
        assertThat(SeloSuperRegras.pior(List.of(Farol.VERDE, Farol.SEM_DADO, Farol.AMARELO))).isEqualTo(Farol.AMARELO);
        assertThat(SeloSuperRegras.pior(List.of(Farol.SEM_DADO))).isEqualTo(Farol.SEM_DADO);
        assertThat(SeloSuperRegras.pior(List.of(Farol.VERDE, Farol.VERMELHO))).isEqualTo(Farol.VERMELHO);
    }

    @Test
    void cancelamentosQueContamParaOSuper() {
        assertThat(SeloSuperRegras.canceladoPelaLoja("LOJA", "Item indisponível")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLoja("MERCHANT", "O pedido está duplicado")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLoja("LOJA", "Suspeita de golpe ou trote")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLoja("IFOOD", "O pedido não foi confirmado pela loja")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLoja("LOGISTICS", "A loja está fechada")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLoja("LOGISTICS", "Cliente não localizado")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLoja("CLIENTE", "O pedido veio com todos os itens errados")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLoja("CLIENTE", "Ninguém poderá receber o pedido")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLoja(null, null)).isFalse();
    }

    @Test
    void cancelamentosDoAnalyticsQueContamParaOSuper() {
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("MERCHANT", "503", "Item indisponível/desatualizado")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("MERCHANT", "507", "Suspeita de golpe ou trote")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("MERCHANT", "860", "Problema com pagamento do cliente")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("SYSTEM", "902", "O pedido não foi confirmado pela loja")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("SYSTEM", "901", "O pedido não foi enviado para a Loja")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("LOGISTICS", "605", "A loja está fechada")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("LOGISTICS", "610", "Cliente não localizado")).isFalse();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("CUSTOMER", "412", "O pedido veio com todos os itens errados")).isTrue();
        assertThat(SeloSuperRegras.canceladoPelaLojaApi("CUSTOMER", "407", "Ninguém poderá receber o pedido")).isFalse();
        assertThat(SeloSuperRegras.origemLegivel("SYSTEM")).isEqualTo("iFood");
    }

    @Test
    void leCancelamentosPorMotivo() throws Exception {
        var resp = new ObjectMapper().readTree("""
                {"data":[{"dateRangeKey":{"value":{"from":"2026-12-01","to":"2026-12-02"}},
                  "groupByKey":{"value":{"cancellationOrigin":"CUSTOMER","cancellationCode":412,
                  "cancellationReason":"O pedido veio com todos os itens errados"},"count":2}},
                 {"dateRangeKey":{"value":{"from":"2026-12-02","to":"2026-12-03"}},
                  "groupByKey":{"value":{"cancellationOrigin":"SYSTEM","cancellationCode":902,
                  "cancellationReason":"O pedido não foi confirmado pela loja"},"count":1}}]}""");
        var cs = com.precificacao.precificacao.painel.LeitorKpis.lerCancelamentos(resp, null);
        assertThat(cs).hasSize(2);
        assertThat(cs.get(0).dia()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(cs.get(0).codigo()).isEqualTo("412");
        assertThat(cs.get(0).quantidade()).isEqualTo(2);
        assertThat(cs.get(1).origem()).isEqualTo("SYSTEM");
    }

    @Test
    void janelaENiveisComoOPortal() {
        assertThat(SeloSuperRegras.inicioJanela(LocalDate.of(2026, 12, 14))).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(SeloSuperRegras.inicioJanela(LocalDate.of(2027, 1, 1))).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(SeloSuperRegras.nivelNota(new BigDecimal("4.66"))).isEqualTo(5); // o Portal mostra 4,7
        assertThat(SeloSuperRegras.nivelNota(new BigDecimal("4.6"))).isEqualTo(4);
        assertThat(SeloSuperRegras.nivelNota(new BigDecimal("4.5"))).isEqualTo(3);
        assertThat(SeloSuperRegras.nivelNota(new BigDecimal("3.8"))).isEqualTo(1);
        assertThat(SeloSuperRegras.nivelCancelamento(new BigDecimal("0.0248"))).isEqualTo(4); // Ceilândia: 2,48%
        assertThat(SeloSuperRegras.nivelCancelamento(new BigDecimal("0.0013"))).isEqualTo(5);
        assertThat(SeloSuperRegras.nivelCancelamento(new BigDecimal("0.0950"))).isEqualTo(1);
        assertThat(SeloSuperRegras.nivelChamados(new BigDecimal("0.0057"))).isEqualTo(5);
        assertThat(SeloSuperRegras.nivelChamados(new BigDecimal("0.04"))).isEqualTo(3);
    }

    @Test
    void criteriosComoOPortal() {
        // Ceilândia em 14/12: 13 cancelamentos e 3 chamados em 524 pedidos, nota 4,5
        var av = new SeloSuperRepository.Avaliacao("m", new BigDecimal("4.5"), 85, "OK", "summary v2.0", null);
        List<SeloSuperService.Criterio> cs = SeloSuperService.criterios(new SeloSuperService.Contagem(524, 13, 3), av);
        assertThat(cs).extracting(SeloSuperService.Criterio::id)
                .containsExactly("pedidos", "avaliacoes", "nota", "cancelamento", "chamados");
        assertThat(cs.get(3).valor()).isEqualByComparingTo("0.0248");
        assertThat(cs.get(3).nivel()).isEqualTo(4);
        assertThat(cs.get(3).farol()).isEqualTo(Farol.VERMELHO);
        assertThat(cs.get(4).valor()).isEqualByComparingTo("0.0057");
        assertThat(cs.get(4).farol()).isEqualTo(Farol.VERDE);
        assertThat(SeloSuperService.nivelPrevisto(cs)).isEqualTo(3); // nota 4,5 = nível 3

        // teto de chamados acima da meta: atenção, não "fora"
        List<SeloSuperService.Criterio> teto = SeloSuperService.criterios(new SeloSuperService.Contagem(400, 0, 12), av);
        assertThat(teto.get(4).farol()).isEqualTo(Farol.AMARELO);

        // poucos pedidos: fora do programa, sem previsão de nível
        List<SeloSuperService.Criterio> pouco = SeloSuperService.criterios(new SeloSuperService.Contagem(116, 0, 0), av);
        assertThat(pouco.get(0).farol()).isEqualTo(Farol.VERMELHO);
        assertThat(SeloSuperService.nivelPrevisto(pouco)).isNull();

        var semAcesso = new SeloSuperRepository.Avaliacao("m", null, null, "SEM_ACESSO", "HTTP 403", null);
        List<SeloSuperService.Criterio> sem = SeloSuperService.criterios(null, semAcesso);
        assertThat(sem.get(0).farol()).isEqualTo(Farol.SEM_DADO);
        assertThat(sem.get(2).detalhe()).contains("módulo Review");
    }

    @Test
    void leOSumarioDeAvaliacoes() throws Exception {
        ObjectMapper m = new ObjectMapper();
        var a = AvaliacoesIfoodClient.lerSumario(m.readTree("{\"totalReviewsCount\":142,\"validReviewsCount\":87,\"score\":4.786}"), "s");
        assertThat(a.nota()).isEqualByComparingTo("4.79");
        assertThat(a.total()).isEqualTo(87);
        var b = AvaliacoesIfoodClient.lerSumario(m.readTree("{\"summary\":{\"averageScore\":4.5,\"total\":12}}"), "s");
        assertThat(b.nota()).isEqualByComparingTo("4.50");
        assertThat(b.total()).isEqualTo(12);
        assertThat(AvaliacoesIfoodClient.itens(m.readTree("{\"reviews\":[{\"score\":5}]}")).size()).isEqualTo(1);
    }
}
