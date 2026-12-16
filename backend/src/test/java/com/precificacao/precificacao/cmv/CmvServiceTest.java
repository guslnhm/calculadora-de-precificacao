package com.precificacao.precificacao.cmv;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class CmvServiceTest {

    @Autowired CmvService cmv;
    @Autowired JdbcTemplate jdbc;

    @Test
    void cmvComHistoricoEItemQueNaoVendeMais() {
        Long loja = jdbc.queryForObject("""
                INSERT INTO lojas (nome, ativo, criado_em, atualizado_em, percentual_imposto, percentual_taxa_ifood)
                VALUES ('Loja CMV teste', true, now(), now(), 6, 23) RETURNING id""", Long.class);
        jdbc.update("INSERT INTO loja_ifood (loja_id, merchant_id, ativo, principal) VALUES (?, 'cmv-merchant-1', true, true)", loja);

        long item = cmv.novoItem(loja, "Poke Salmão", new BigDecimal("15.40"), new BigDecimal("44.90"));
        assertThatThrownBy(() -> cmv.novoItem(loja, "poke salmão", null, null)).isInstanceOf(IllegalArgumentException.class);

        cmv.salvarCmv(item, new BigDecimal("16.9"));
        cmv.salvarCmv(item, new BigDecimal("16.90"));   // mesmo valor: não vira linha
        cmv.salvarCmv(item, new BigDecimal("18.20"));
        List<CmvHistorico.Mudanca> h = cmv.historico(item);
        assertThat(h).extracting(CmvHistorico.Mudanca::cmv).containsExactly(
                new BigDecimal("18.20"), new BigDecimal("16.90"), new BigDecimal("15.40"));
        assertThat(h.get(0).anterior()).isEqualByComparingTo("16.90");
        assertThat(h.get(2).fonte()).isEqualTo(CmvHistorico.CADASTRO);

        CmvService.LojaCmv l = cmv.loja(loja);
        CmvService.ItemCmv i = l.itens().get(0);
        assertThat(i.cmvPercentual()).isEqualByComparingTo("40.5");
        assertThat(i.lucroPercentual()).isNotNull();
        assertThat(l.unidades()).hasSize(1);

        cmv.comercializado(item, false);
        assertThat(cmv.loja(loja).resumo()).containsEntry("vendendo", 0).containsEntry("naoComercializados", 1);

        assertThat(cmv.lojasDasChaves(List.of("cmv-merchant-1", "bi:3"))).containsExactly(loja);
        assertThat(cmv.lojasDasChaves(List.of("outra"))).isEmpty();
    }
}
