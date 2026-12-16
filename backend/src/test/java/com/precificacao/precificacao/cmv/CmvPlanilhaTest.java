package com.precificacao.precificacao.cmv;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class CmvPlanilhaTest {

    @Autowired CmvPlanilha planilha;
    @Autowired CmvService cmv;
    @Autowired JdbcTemplate jdbc;

    static ByteArrayInputStream xlsx(Object[][] linhas) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet();
            s.createRow(0).createCell(0).setCellValue("Item");
            for (int i = 0; i < linhas.length; i++) {
                Row r = s.createRow(i + 1);
                r.createCell(0).setCellValue((String) linhas[i][0]);
                if (linhas[i][1] != null) {
                    r.createCell(1).setCellValue((Double) linhas[i][1]);
                }
            }
            wb.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        }
    }

    @Test
    void sugereConfirmaELembra() throws Exception {
        Long loja = jdbc.queryForObject("INSERT INTO lojas (nome, ativo, criado_em, atualizado_em) VALUES ('Planilha teste', true, now(), now()) RETURNING id", Long.class);
        long salmao = cmv.novoItem(loja, "Poke Salmão Tradicional", new BigDecimal("16.90"), null);
        long veg = cmv.novoItem(loja, "Poke Vegano da Casa", null, null);

        CmvPlanilha.Previa p = planilha.ler(loja, xlsx(new Object[][]{
                {"Poke Salmão Tradicional", 18.2}, {"Poke veg casa", 9.8}, {"Gyoza 6 un", 7.4}, {"Sem custo", null}}));
        assertThat(p.linhas()).extracting(CmvPlanilha.Linha::situacao).containsExactly("IGUAL", "PARECIDO", "SEM");
        assertThat(p.linhas().get(1).itemId()).isEqualTo(veg);
        assertThat(p.ignoradas()).isEqualTo(1);

        CmvPlanilha.Resultado r = planilha.salvar(loja, List.of(
                new CmvPlanilha.Decisao("Poke Salmão Tradicional", new BigDecimal("18.2"), salmao, false),
                new CmvPlanilha.Decisao("Poke veg casa", new BigDecimal("9.8"), veg, false),
                new CmvPlanilha.Decisao("Gyoza 6 un", new BigDecimal("7.4"), null, true)));
        assertThat(r.atualizados()).isEqualTo(2);
        assertThat(r.criados()).isEqualTo(1);
        assertThat(cmv.historico(salmao).get(0).fonte()).isEqualTo(CmvHistorico.PLANILHA);

        // na próxima planilha, "Poke veg casa" já cai no item certo
        CmvPlanilha.Previa p2 = planilha.ler(loja, xlsx(new Object[][]{{"Poke veg casa", 10.0}}));
        assertThat(p2.linhas().get(0).origem()).isEqualTo("MEMORIA");
        assertThat(p2.linhas().get(0).itemId()).isEqualTo(veg);
    }
}
