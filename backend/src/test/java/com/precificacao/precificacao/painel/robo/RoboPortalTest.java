package com.precificacao.precificacao.painel.robo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Robô do Portal: token, sessão criptografada, tarefas e o preenchimento sem sobrescrever o que é manual. */
@SpringBootTest
@TestPropertySource(properties = {
        "ROBO_PORTAL_TOKEN=token-de-teste-do-robo-123456789",
        "ROBO_PORTAL_CHAVE=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
class RoboPortalTest {

    static final String M = "robo-loja";

    @Autowired RoboPortal robo;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void limpar() {
        jdbc.update("DELETE FROM painel_funil WHERE chave LIKE 'robo-%'");
        jdbc.update("DELETE FROM painel_manual WHERE chave LIKE 'robo-%'");
        jdbc.update("DELETE FROM painel_acompanhamento_semana WHERE chave LIKE 'robo-%'");
        jdbc.update("DELETE FROM painel_acompanhamento WHERE chave LIKE 'robo-%'");
        jdbc.update("DELETE FROM painel_alteracao_cardapio WHERE chave LIKE 'robo-%'");
        jdbc.update("DELETE FROM ifood_merchant WHERE merchant_id LIKE 'robo-%'");
        jdbc.update("INSERT INTO ifood_merchant (merchant_id, nome, ativo) VALUES (?, 'Loja do Robô', TRUE)", M);
    }

    @Test
    void tokenESessaoCriptografada() {
        assertThat(robo.configurado()).isTrue();
        assertThat(robo.tokenValido("token-de-teste-do-robo-123456789")).isTrue();
        assertThat(robo.tokenValido("outro")).isFalse();
        assertThat(robo.tokenValido(null)).isFalse();

        robo.salvarSessao("{\"cookies\":[{\"name\":\"a\",\"value\":\"b\"}]}");
        byte[] guardado = jdbc.queryForObject("SELECT conteudo FROM robo_portal_sessao WHERE id = 1", byte[].class);
        assertThat(new String(guardado)).doesNotContain("cookies"); // não fica em texto
        assertThat(robo.lerSessao()).contains("\"cookies\"");
        robo.sessaoExpirou();
        assertThat(robo.lerSessao()).isNull();
        robo.salvarSessao("{\"cookies\":[],\"origins\":[]}");
        assertThat(robo.lerSessao()).isNotNull();
    }

    @Test
    void preencheOQueFaltaSemSobrescreverOManual() {
        LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        LocalDate seg = hoje.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
        LocalDate seg2 = seg.minusWeeks(1);
        // a semana retrasada já tem conversão lançada à mão
        jdbc.update("""
                INSERT INTO painel_manual (chave, periodo_tipo, data_inicio, conversao, atualizado_em, atualizado_por)
                VALUES (?, 'SEMANAL', ?, 0.2, now(), 'Gustavo')""", M, Date.valueOf(seg2));

        List<RoboPortal.Tarefa> t = robo.tarefas().stream().filter(x -> x.chave().equals(M)).toList();
        assertThat(t).anySatisfy(x -> assertThat(x.de()).isEqualTo(seg));
        assertThat(t).noneSatisfy(x -> assertThat(x.de()).isEqualTo(seg2)); // já tem
        assertThat(t).anySatisfy(x -> assertThat(x.tipo()).isEqualTo("MES"));

        int n = robo.registrar(List.of(
                new RoboPortal.Resultado(M, "SEMANA", seg, seg.plusDays(6), 119, 100, 39, 37, 14, new BigDecimal("0.1176")),
                new RoboPortal.Resultado(M, "SEMANA", seg2, seg2.plusDays(6), 166, 50, 13, 11, 1, null)));
        assertThat(n).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT conversao FROM painel_manual WHERE chave = ? AND periodo_tipo = 'SEMANAL' AND data_inicio = ?",
                BigDecimal.class, M, Date.valueOf(seg))).isEqualByComparingTo("0.1176");
        // a lançada à mão fica
        assertThat(jdbc.queryForObject("SELECT conversao FROM painel_manual WHERE chave = ? AND periodo_tipo = 'SEMANAL' AND data_inicio = ?",
                BigDecimal.class, M, Date.valueOf(seg2))).isEqualByComparingTo("0.2");
        // conversão calculada quando o Portal não mostra: 1 / 166
        assertThat(jdbc.queryForObject("SELECT conversao FROM painel_funil WHERE chave = ? AND inicio = ?",
                BigDecimal.class, M, Date.valueOf(seg2))).isEqualByComparingTo("0.0060");
        // o que foi lido não volta para a lista
        assertThat(robo.tarefas()).noneMatch(x -> x.chave().equals(M) && x.de().equals(seg));
        // o robô pode corrigir o que ele mesmo lançou
        robo.registrar(List.of(new RoboPortal.Resultado(M, "SEMANA", seg, seg.plusDays(6), 120, 100, 39, 37, 15, new BigDecimal("0.125"))));
        assertThat(jdbc.queryForObject("SELECT conversao FROM painel_manual WHERE chave = ? AND periodo_tipo = 'SEMANAL' AND data_inicio = ?",
                BigDecimal.class, M, Date.valueOf(seg))).isEqualByComparingTo("0.125");
    }

    @Test
    void semanasDosNovosMentorados() {
        LocalDate semana = LocalDate.parse("2031-03-10");
        LocalDate dia = LocalDate.parse("2031-03-13");
        jdbc.update("INSERT INTO painel_alteracao_cardapio (chave, semana, marcado, atualizado_em) VALUES (?, ?, TRUE, now())",
                M, Date.valueOf(semana));
        jdbc.update("INSERT INTO painel_acompanhamento (chave, semana, dia) VALUES (?, ?, ?)", M, Date.valueOf(semana), Date.valueOf(dia));
        robo.registrar(List.of(
                new RoboPortal.Resultado(M, "ACOMPANHAMENTO", dia, dia.plusDays(6), 119, null, null, null, 14, new BigDecimal("0.1176")),
                new RoboPortal.Resultado(M, "ACOMPANHAMENTO", dia.plusDays(2), dia.plusDays(8), 50, null, null, null, 5, null)));
        assertThat(jdbc.queryForObject("SELECT visitas FROM painel_acompanhamento_semana WHERE chave = ? AND inicio = ?",
                Integer.class, M, Date.valueOf(dia))).isEqualTo(119);
        // janela que não é do acompanhamento não entra
        assertThat(jdbc.queryForObject("SELECT count(*) FROM painel_acompanhamento_semana WHERE chave = ? AND inicio = ?",
                Integer.class, M, Date.valueOf(dia.plusDays(2)))).isZero();
    }
}
