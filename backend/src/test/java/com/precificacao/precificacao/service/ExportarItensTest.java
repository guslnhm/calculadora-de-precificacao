package com.precificacao.precificacao.service;

import com.precificacao.precificacao.entity.Item;
import com.precificacao.precificacao.entity.Loja;
import com.precificacao.precificacao.enums.Plataforma;
import com.precificacao.precificacao.repository.ItemRepository;
import com.precificacao.precificacao.repository.LojaConfiguracaoPlataformaRepository;
import com.precificacao.precificacao.repository.LojaRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExportarItensTest {

    @Test
    void exportaItensComCmvEPrecos() throws Exception {
        Loja loja = new Loja();
        loja.setId(7L);
        loja.setNome("Loja Teste");
        loja.setPercentualLucro(new BigDecimal("15"));
        Item a = item(1L, loja, "Açaí 500 ml", "7.90", "32.90");
        Item b = item(2L, loja, "Água", "1.50", null);

        ItemRepository itens = mock(ItemRepository.class);
        LojaRepository lojas = mock(LojaRepository.class);
        LojaConfiguracaoPlataformaRepository cfg = mock(LojaConfiguracaoPlataformaRepository.class);
        when(lojas.findById(7L)).thenReturn(Optional.of(loja));
        when(itens.findByLojaIdAndAtivoTrue(7L)).thenReturn(List.of(b, a));
        when(cfg.findByLojaIdAndPlataforma(7L, Plataforma.FOOD99)).thenReturn(Optional.empty());

        byte[] xlsx = new ItemService(itens, lojas, cfg).exportarItens(7L);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet s = wb.getSheetAt(0);
            assertThat(s.getRow(0).getCell(0).getStringCellValue()).startsWith("Loja Teste");
            Row cab = s.getRow(2);
            assertThat(cab.getCell(0).getStringCellValue()).isEqualTo("Item");
            assertThat(cab.getCell(3).getStringCellValue()).isEqualTo("Preço iFood (R$)");
            assertThat(cab.getLastCellNum()).isEqualTo((short) 8); // sem colunas da 99 (nenhum preço salvo)
            Row l1 = s.getRow(3);
            assertThat(l1.getCell(0).getStringCellValue()).isEqualTo("Açaí 500 ml"); // ordem alfabética
            assertThat(l1.getCell(1).getNumericCellValue()).isEqualTo(7.90);
            assertThat(l1.getCell(3).getNumericCellValue()).isEqualTo(32.90);
            assertThat(l1.getCell(4).getNumericCellValue()).isEqualTo(0.2401, org.assertj.core.data.Offset.offset(1e-9));
            assertThat(l1.getCell(5).getNumericCellValue()).isEqualTo(0.15);
            Row l2 = s.getRow(4);
            assertThat(l2.getCell(0).getStringCellValue()).isEqualTo("Água");
            assertThat(l2.getCell(3).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.BLANK);
        }
    }

    private static Item item(Long id, Loja loja, String nome, String cmv, String preco) {
        Item i = new Item();
        i.setId(id);
        i.setLoja(loja);
        i.setNomeItem(nome);
        i.setCmv(new BigDecimal(cmv));
        i.setPrecoVendaAtualIfood(preco == null ? null : new BigDecimal(preco));
        i.setDataPrecificacao(preco == null ? null : LocalDateTime.of(2026, 11, 20, 10, 0));
        i.setAtivo(true);
        return i;
    }
}
