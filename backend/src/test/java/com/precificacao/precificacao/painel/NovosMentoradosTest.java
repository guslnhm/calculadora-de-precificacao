package com.precificacao.precificacao.painel;

import com.precificacao.precificacao.cardapio.CardapioTest.Relogio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Novos mentorados: semanas contadas do dia da alteração, comparação com as 4 semanas antes e com a carteira,
 * conversão lançada à mão e os alertas.
 */
@SpringBootTest
class NovosMentoradosTest {

    static final String A = "nm-a";
    static final String B = "nm-b";
    static final LocalDate SEGUNDA = LocalDate.parse("2031-03-10");
    static final LocalDate ALT = LocalDate.parse("2031-03-13"); // quinta

    @Autowired JdbcTemplate jdbc;
    @Autowired PainelRepository repo;
    NovosMentorados nm;

    @BeforeEach
    void preparar() {
        for (String t : new String[]{"painel_dia", "ifood_merchant"}) {
            jdbc.update("DELETE FROM " + t + " WHERE merchant_id LIKE 'nm-%'");
        }
        jdbc.update("DELETE FROM painel_alteracao_cardapio WHERE chave LIKE 'nm-%'");
        jdbc.update("DELETE FROM painel_acompanhamento WHERE chave LIKE 'nm-%'");
        jdbc.update("DELETE FROM painel_acompanhamento_semana WHERE chave LIKE 'nm-%'");
        jdbc.update("INSERT INTO ifood_merchant (merchant_id, nome, ativo) VALUES (?, 'Padaria NM', TRUE), (?, 'Outra NM', TRUE)", A, B);
        // 4 semanas antes: 10 pedidos e R$ 500 por dia; depois: 12 pedidos e R$ 660 por dia (+32%).
        // A outra loja (a carteira) vende igual o tempo todo.
        for (LocalDate d = ALT.minusDays(28); d.isBefore(ALT.plusDays(40)); d = d.plusDays(1)) {
            boolean depois = !d.isBefore(ALT);
            dia(A, d, depois ? 12 : 10, depois ? 660 : 500, depois ? 3 : 2);
            dia(B, d, 20, 1000, 4);
        }
        jdbc.update("INSERT INTO painel_alteracao_cardapio (chave, semana, marcado, atualizado_em) VALUES (?, ?, TRUE, now())",
                A, Date.valueOf(SEGUNDA));
        // hoje = 30 dias depois da alteração: semanas 1 a 4 fechadas, semana 5 com 2 dias (os dados vão até ontem)
        Relogio r = new Relogio(Instant.parse("2031-04-12T15:00:00Z"));
        nm = new NovosMentorados(repo, new PainelService(repo, r, ZoneId.of("America/Sao_Paulo")));
    }

    void dia(String m, LocalDate d, int pedidos, int gmv, int novos) {
        jdbc.update("""
                INSERT INTO painel_dia (merchant_id, dia, pedidos, cancelados, gmv, gmv_cancelado, novos_clientes, coletado_em)
                VALUES (?, ?, ?, 0, ?, 0, ?, now())""", m, Date.valueOf(d), pedidos, BigDecimal.valueOf(gmv), novos);
    }

    @Test
    void semanasDoDiaDaAlteracaoContraAntesECarteira() {
        // sem o dia informado, as semanas começam na segunda marcada; com o dia, na quinta
        assertThat(nm.detalhe(A, null).resumo().dia()).isEqualTo(SEGUNDA);
        assertThatThrownBy(() -> nm.salvarDia(A, SEGUNDA, SEGUNDA.plusDays(9), "eu")).isInstanceOf(IllegalArgumentException.class);
        nm.salvarDia(A, SEGUNDA, ALT, "eu");

        var d = nm.detalhe(A, null);
        assertThat(d.resumo().dia()).isEqualTo(ALT);
        assertThat(d.resumo().diaInformado()).isTrue();
        assertThat(d.resumo().semanaAtual()).isEqualTo(5);
        assertThat(d.resumo().diasNaSemana()).isEqualTo(2);
        assertThat(d.semanas()).hasSize(5);
        assertThat(d.semanas().get(0).inicio()).isEqualTo(ALT);
        assertThat(d.semanas().get(0).completa()).isTrue();
        assertThat(d.semanas().get(4).completa()).isFalse();

        assertThat(d.antes().faturamento()).isEqualByComparingTo("3500");
        assertThat(d.antes().pedidos()).isEqualByComparingTo("70");
        assertThat(d.depois().faturamento()).isEqualByComparingTo("4620");
        assertThat(d.resumo().variacaoFaturamento()).isEqualByComparingTo("32.0");
        assertThat(d.resumo().variacaoCarteira()).isEqualByComparingTo("0.0");
        assertThat(d.resumo().status()).isEqualTo("POSITIVO");
        assertThat(d.leituras()).anySatisfy(l -> assertThat(l.texto()).contains("+32,0%"));
        assertThat(d.diaSemana()).hasSize(7);
        assertThat(d.diaSemana().get(0).antes()).isEqualByComparingTo("500");
        assertThat(d.resumo().alertas()).anySatisfy(a -> assertThat(a.texto()).contains("falta lançar visitas"));

        // conversão lançada abaixo da meta em duas semanas → alerta
        nm.salvarSemana(A, ALT, 400, new BigDecimal("0.12"), true, null, null, false, "eu");
        nm.salvarSemana(A, ALT.plusDays(7), 410, new BigDecimal("0.13"), true, "AJUSTAR", "Rever fotos", true, "eu");
        nm.salvarSemana(A, ALT.plusDays(7), null, null, false, "ALINHAR", "Ligar para o dono", true, "eu");
        d = nm.detalhe(A, null);
        assertThat(d.resumo().alertas()).anySatisfy(a -> assertThat(a.texto()).isEqualTo("conversão abaixo de 15%"));
        assertThat(d.semanas().get(1).conversao()).isEqualByComparingTo("0.13"); // decisão não apagou a conversão
        assertThat(d.semanas().get(1).decisao()).isEqualTo("ALINHAR");
        assertThat(d.semanas().get(1).anotacao()).isEqualTo("Ligar para o dono");
        assertThatThrownBy(() -> nm.salvarSemana(A, ALT, null, null, false, "X", null, true, "eu"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(nm.lista(false)).anySatisfy(r -> {
            assertThat(r.chave()).isEqualTo(A);
            assertThat(r.semanaAtual()).isEqualTo(5);
        });
        assertThat(nm.lista(true)).noneMatch(r -> r.chave().equals(A));
    }

    @Test
    void semanaUmEmAndamentoAguarda() {
        nm = new NovosMentorados(repo, new PainelService(repo, new Relogio(Instant.parse("2031-03-15T15:00:00Z")),
                ZoneId.of("America/Sao_Paulo")));
        nm.salvarDia(A, SEGUNDA, ALT, "eu");
        var d = nm.detalhe(A, null);
        assertThat(d.resumo().status()).isEqualTo("AGUARDANDO");
        assertThat(d.resumo().semanaAtual()).isEqualTo(1);
        assertThat(d.depois()).isNull();
    }

    @Test
    void lojaQueJaVinhaCaindoEstaRecuperando() {
        // começo das 4 semanas: R$ 1.000/dia; depois cai até R$ 200/dia na semana antes; depois da alteração, R$ 400/dia
        jdbc.update("DELETE FROM painel_dia WHERE merchant_id = ?", A);
        for (LocalDate d = ALT.minusDays(28); d.isBefore(ALT.plusDays(40)); d = d.plusDays(1)) {
            long antes = java.time.temporal.ChronoUnit.DAYS.between(d, ALT);
            int gmv = antes > 14 ? 1000 : antes > 7 ? 600 : antes > 0 ? 200 : 400;
            dia(A, d, gmv / 50, gmv, 2);
        }
        nm.salvarDia(A, SEGUNDA, ALT, "eu");
        nm.salvarSemana(A, ALT.minusDays(7), 160, new BigDecimal("0.006"), true, null, null, false, "eu");
        nm.salvarSemana(A, ALT.plusDays(21), 120, new BigDecimal("0.1176"), true, null, null, false, "eu");
        var d = nm.detalhe(A, null);
        assertThat(d.resumo().tendenciaAntes()).isEqualTo("QUEDA");
        assertThat(d.resumo().variacaoAntes()).isEqualByComparingTo("-80.0");
        assertThat(d.resumo().variacaoFaturamento()).isEqualByComparingTo("-42.9"); // contra a média das 4 semanas
        assertThat(d.resumo().variacaoSemanaAntes()).isEqualByComparingTo("100.0");
        assertThat(d.resumo().status()).isEqualTo("RECUPERANDO");
        assertThat(d.resumo().alertas()).anySatisfy(a -> assertThat(a.texto()).isEqualTo("já vinha em queda antes"));
        assertThat(d.leituras().get(1).titulo()).isEqualTo("Já vinha caindo.");
        assertThat(d.leituras().get(1).texto()).contains("+100,0%").contains("de 0,6% para 11,8%");
    }

    @Test
    void vinculoDaOperacaoAntigaLevaAsMarcacoesParaALoja() {
        // a alteração foi marcada antes do vínculo, na chave da operação da base antiga (caso da Expresso 400)
        jdbc.update("DELETE FROM painel_operacao_vinculo WHERE id_operacao = 990001");
        jdbc.update("DELETE FROM painel_alteracao_cardapio WHERE chave = 'bi:990001'");
        jdbc.update("DELETE FROM painel_manual WHERE chave IN ('bi:990001', ?)", B);
        jdbc.update("INSERT INTO painel_alteracao_cardapio (chave, semana, marcado, atualizado_em) VALUES ('bi:990001', ?, TRUE, now())",
                Date.valueOf(SEGUNDA.plusWeeks(1)));
        jdbc.update("""
                INSERT INTO painel_manual (chave, periodo_tipo, data_inicio, conversao, atualizado_em)
                VALUES ('bi:990001', 'SEMANAL', ?, 0.0737, now())""", Date.valueOf(SEGUNDA));
        assertThat(nm.lista(false)).noneMatch(r -> r.chave().equals(B));

        repo.vincular(990001, B, "MANUAL", java.time.OffsetDateTime.now());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM painel_alteracao_cardapio WHERE chave = 'bi:990001'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT conversao FROM painel_manual WHERE chave = ? AND data_inicio = ?", BigDecimal.class,
                B, Date.valueOf(SEGUNDA))).isEqualByComparingTo("0.0737");
        assertThat(nm.lista(false)).anyMatch(r -> r.chave().equals(B));
        // de novo (a importação revincula sempre): não muda nada nem dá erro
        repo.vincular(990001, B, "MANUAL", java.time.OffsetDateTime.now());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM painel_alteracao_cardapio WHERE chave = ?", Integer.class, B)).isEqualTo(1);
        jdbc.update("DELETE FROM painel_operacao_vinculo WHERE id_operacao = 990001");
        jdbc.update("DELETE FROM painel_manual WHERE chave = ?", B);
    }

    @Test
    void alteracaoDaNoveNoveNaoContaComoDoIfood() {
        // marca só na 99: a loja não entra em novos mentorados (que olha o iFood)
        repo.marcarAlteracaoCardapio(B, SEGUNDA.plusWeeks(1), true, "eu", "99FOOD");
        assertThat(nm.lista(false)).noneMatch(r -> r.chave().equals(B));
        var porPlat = repo.alteracoesCardapio(B, "SEMANAL", SEGUNDA, SEGUNDA.plusWeeks(2));
        assertThat(porPlat.get(SEGUNDA.plusWeeks(1))).containsExactly("99FOOD");

        // a do iFood na mesma semana fica ao lado da da 99, sem apagar
        repo.marcarAlteracaoCardapio(B, SEGUNDA.plusWeeks(1), true, "eu", "IFOOD");
        assertThat(repo.alteracoesCardapio(B, "SEMANAL", SEGUNDA, SEGUNDA.plusWeeks(2)).get(SEGUNDA.plusWeeks(1)))
                .containsExactly("99FOOD", "IFOOD");
        assertThat(nm.lista(false)).anyMatch(r -> r.chave().equals(B));

        // desmarcar a da 99 não mexe na do iFood
        repo.marcarAlteracaoCardapio(B, SEGUNDA.plusWeeks(1), false, "eu", "99FOOD");
        assertThat(repo.alteracoesCardapio(B, "SEMANAL", SEGUNDA, SEGUNDA.plusWeeks(2)).get(SEGUNDA.plusWeeks(1)))
                .containsExactly("IFOOD");
        assertThat(repo.semanasComAlteracao(B, SEGUNDA, SEGUNDA.plusWeeks(2), "99FOOD")).isEmpty();
        jdbc.update("DELETE FROM painel_alteracao_cardapio WHERE chave = ?", B);
    }
}
