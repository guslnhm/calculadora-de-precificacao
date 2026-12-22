package com.precificacao.precificacao.painel.rqs;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** RQS da 99: faixas das métricas (99 Admin, dez/2026), leitura, o que falta, Joia e alerta no grupo Admin. */
@SpringBootTest
class RqsTest {

    static final String L = "rqs-teste";

    @Autowired RqsService rqs;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void limpar() {
        jdbc.update("DELETE FROM rqs_leitura WHERE shop_id LIKE 'rqs-%'");
        jdbc.update("DELETE FROM rqs_mes WHERE shop_id LIKE 'rqs-%'");
        jdbc.update("DELETE FROM whatsapp_envio WHERE grupo = 'Admin RQS teste'");
        jdbc.update("DELETE FROM whatsapp_grupo WHERE nome = 'Admin RQS teste'");
        jdbc.update("DELETE FROM food99_loja WHERE shop_id LIKE 'rqs-%'");
        jdbc.update("INSERT INTO food99_loja (shop_id, nome, vinculada, atualizado_em) VALUES (?, 'Padaria RQS', TRUE, now())", L);
    }

    static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void faixasDasMetricas() {
        assertThat(RqsRegras.ONLINE.pontos(d("95.7"))).isEqualByComparingTo("1.5");
        assertThat(RqsRegras.ONLINE.pontos(d("97"))).isEqualByComparingTo("2");
        assertThat(RqsRegras.ONLINE.pontos(d("69.9"))).isEqualByComparingTo("0");
        assertThat(RqsRegras.FOTOS.pontos(d("100"))).isEqualByComparingTo("2");
        assertThat(RqsRegras.FOTOS.pontos(d("94.9"))).isEqualByComparingTo("1");
        assertThat(RqsRegras.FOTOS.pontos(d("89.9"))).isEqualByComparingTo("0.5");
        assertThat(RqsRegras.CANCELAMENTOS.pontos(d("5.3"))).isEqualByComparingTo("0.5");
        assertThat(RqsRegras.CANCELAMENTOS.pontos(d("1.0"))).isEqualByComparingTo("1.5"); // 1% não incluído no 2
        assertThat(RqsRegras.CANCELAMENTOS.pontos(d("0"))).isEqualByComparingTo("2");
        assertThat(RqsRegras.CANCELAMENTOS.pontos(d("12.5"))).isEqualByComparingTo("0");
        assertThat(RqsRegras.ITENS.pontos(d("0"))).isEqualByComparingTo("2");
        assertThat(RqsRegras.AVALIACAO.pontos(d("4.5"))).isEqualByComparingTo("1.5");
        assertThat(RqsRegras.AVALIACAO.pontos(d("4.7"))).isEqualByComparingTo("2");
        assertThat(RqsRegras.AVALIACAO.pontos(d("2.9"))).isEqualByComparingTo("0");
        assertThat(RqsRegras.faixa(d("9"))).isEqualTo("NOVE"); // só a nota: sem os requisitos, não é Joia
        assertThat(RqsRegras.faixa(d("7"))).isEqualTo("BOA");
        assertThat(RqsRegras.faixa(d("6.5"))).isEqualTo("ABAIXO");
    }

    @Test
    void leituraOQueFaltaEAlerta() {
        jdbc.update("INSERT INTO whatsapp_grupo (nome, chat_id, todas_lojas, admin, avisar_retorno, ativo) VALUES ('Admin RQS teste', 'x@g.us', FALSE, TRUE, FALSE, TRUE)");
        LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        // a Asa Norte em 21/12: 7,5
        var l = rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje.minusDays(2), null, d("95.7"), d("100"), d("5.3"), d("0"),
                d("4.5"), 18, null, "ROTINA"), "robô");
        assertThat(l.nota()).isEqualByComparingTo("7.5");
        assertThat(l.cancelamentosPts()).isEqualByComparingTo("0.5");

        var det = rqs.detalhe(L);
        assertThat(det.loja().faixa()).isEqualTo("BOA");
        assertThat(det.loja().falta()).startsWith("Para 9: +1,5").contains("cancelamentos da loja abaixo de 5% → 1");
        assertThat(det.analise()).anySatisfy(a -> assertThat(a.titulo()).contains("Joia: falta").contains("60 pedidos"));
        assertThat(det.loja().metricas()).hasSize(5);
        // 7,5: folga de 0,5; perder 1 ponto (6,5) tira das promoções — 0,5 só não basta
        assertThat(det.analise()).anySatisfy(a -> assertThat(a.texto())
                .isEqualTo("Folga de só 0,5 ponto até o corte: se a loja perder 1 ponto (uma métrica caindo duas faixas, ou duas métricas caindo uma faixa cada), sai das promoções."));
        assertThat(RqsService.pontos(d("3"))).isEqualTo("3 pontos");
        assertThat(RqsService.pontos(d("1.5"))).isEqualTo("1,5 ponto");
        assertThat(det.loja().metricas().get(0).proxima()).isEqualTo("97% ou mais → 2");

        // caiu para baixo de 7 → avisa o Admin (em modo sombra nos testes)
        rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje.minusDays(1), null, d("95.7"), d("100"), d("12.5"), d("0"),
                d("4.4"), 17, null, "ROTINA"), "robô");
        List<String> envios = jdbc.queryForList("SELECT corpo FROM whatsapp_envio WHERE grupo = 'Admin RQS teste'", String.class);
        assertThat(envios).anySatisfy(t -> assertThat(t).contains("Padaria RQS").contains("Caiu de 7,5 para *6,5*").contains("abaixo de 7"));

        var cart = rqs.carteira();
        assertThat(cart.lojas()).anySatisfy(x -> {
            assertThat(x.shopId()).isEqualTo(L);
            assertThat(x.faixa()).isEqualTo("ABAIXO");
        });
        assertThat(cart.contagem().get("ABAIXO")).isGreaterThanOrEqualTo(1);
        assertThat(rqs.resumoMensal()).contains("Abaixo de 7").contains("Padaria RQS: 6,5");

        assertThatThrownBy(() -> rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje.plusDays(1), d("8"), null, null, null,
                null, null, null, null, null), "eu")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje, null, d("120"), null, null,
                null, null, null, null, null), "eu")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void joiaSoComOsTresRequisitos() {
        jdbc.update("INSERT INTO whatsapp_grupo (nome, chat_id, todas_lojas, admin, avisar_retorno, ativo) VALUES ('Admin RQS teste', 'x@g.us', FALSE, TRUE, FALSE, TRUE)");
        LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        // Bravo Hamburgueria em 21/12: 9,5, todas as métricas com 1,5+ e 2478 pedidos → Joia
        var bravo = rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje.minusDays(3), null, d("100"), d("100"), d("0.1"), d("1.1"),
                d("4.8"), 2478, null, "ROTINA"), "robô");
        assertThat(bravo.nota()).isEqualByComparingTo("9.5");
        var det = rqs.detalhe(L);
        assertThat(det.loja().faixa()).isEqualTo("JOIA");
        assertThat(det.loja().falta()).isEqualTo("Joia garantida se mantiver até o corte");
        assertThat(det.loja().joia()).hasSize(3).allSatisfy(r -> assertThat(r.ok()).isTrue());
        assertThat(det.loja().joia().get(1).atual()).isEqualTo("menor: 1,5 ponto(s)");

        // Placid em 21/12: 9,0 mas itens 2,3% (1 ponto) → 9+ sem o selo; avisa que perdeu a Joia
        rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje.minusDays(2), null, d("99.6"), d("100"), d("0"), d("2.3"),
                d("4.8"), 87, null, "ROTINA"), "robô");
        det = rqs.detalhe(L);
        assertThat(det.loja().faixa()).isEqualTo("NOVE");
        assertThat(det.loja().falta()).startsWith("Cupom de R$ 300 garantido; para o selo Joia falta ")
                .contains("itens ausentes ou incorretos abaixo de 2% (hoje 2,3%)");
        assertThat(det.loja().joia().get(1).ok()).isFalse();
        assertThat(det.analise()).anySatisfy(a -> assertThat(a.titulo()).isEqualTo("9 ou mais, sem o selo Joia."));
        List<String> envios = jdbc.queryForList("SELECT corpo FROM whatsapp_envio WHERE grupo = 'Admin RQS teste'", String.class);
        assertThat(envios).anySatisfy(t -> assertThat(t).contains("Caiu de 9,5 para *9*").contains("perdeu o selo Joia"));

        // Oliva Café em 21/12: 10, mas só 30 pedidos em 30 dias → 9+ sem o selo
        rqs.salvarLeitura(L, new RqsService.LeituraRequest(hoje.minusDays(1), null, d("98.3"), d("100"), d("0"), d("0"),
                d("4.8"), 30, null, "ROTINA"), "robô");
        det = rqs.detalhe(L);
        assertThat(det.loja().faixa()).isEqualTo("NOVE");
        assertThat(det.loja().falta()).contains("60 pedidos em 30 dias (tem 30)");
        assertThat(det.loja().joia().get(2).atual()).isEqualTo("30 pedido(s)");
        assertThat(rqs.carteira().contagem()).containsKey("NOVE");
    }

    @Test
    void campanhasEMes() {
        var cs = rqs.salvarCampanhas(List.of(
                new RqsService.CampanhaRequest("DecBSB>=30%OFF Coparticipação", "30%, 40%, 50%", d("25"), LocalDate.now(), LocalDate.now().plusDays(40)),
                new RqsService.CampanhaRequest(">=20%OFF", "20%, 30%, 40%, 50%", d("0"), null, null)));
        assertThat(cs).hasSize(2);
        assertThat(cs.get(0).subsidio()).isEqualByComparingTo("25");
        rqs.salvarMes(L, LocalDate.now().withDayOfMonth(1).minusMonths(1), d("7.5"), "Cupom de anúncio R$ 100");
        assertThat(rqs.detalhe(L).meses()).hasSize(1);
    }
}
