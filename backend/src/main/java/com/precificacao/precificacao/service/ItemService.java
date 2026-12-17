package com.precificacao.precificacao.service;

import com.precificacao.precificacao.dto.ImportacaoItensResponseDTO;
import com.precificacao.precificacao.dto.ItemRequestDTO;
import com.precificacao.precificacao.dto.ItemResponseDTO;
import com.precificacao.precificacao.dto.SalvarPrecoVendaRequestDTO;
import com.precificacao.precificacao.entity.Item;
import com.precificacao.precificacao.entity.Loja;
import com.precificacao.precificacao.repository.ItemRepository;
import com.precificacao.precificacao.repository.LojaRepository;
import com.precificacao.precificacao.reajuste.NomesParecidos;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.precificacao.precificacao.enums.Plataforma;
import com.precificacao.precificacao.entity.LojaConfiguracaoPlataforma;
import com.precificacao.precificacao.enums.Plataforma;
import com.precificacao.precificacao.repository.LojaConfiguracaoPlataformaRepository;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.math.RoundingMode;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ItemService {

    private final ItemRepository itemRepository;
    private final LojaRepository lojaRepository;
    private final LojaConfiguracaoPlataformaRepository configuracaoRepository;

    private com.precificacao.precificacao.cmv.CmvHistorico historico;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHistorico(com.precificacao.precificacao.cmv.CmvHistorico historico) {
        this.historico = historico;
    }

    private void registrarCmv(Item item, java.math.BigDecimal anterior, String fonte) {
        if (historico != null && item.getId() != null) {
            historico.registrar(item.getId(), item.getCmv(), anterior, fonte);
        }
    }

    public ItemService(ItemRepository itemRepository, LojaRepository lojaRepository, LojaConfiguracaoPlataformaRepository configuracaoRepository) {
        this.itemRepository = itemRepository;
        this.lojaRepository = lojaRepository;
        this.configuracaoRepository = configuracaoRepository;
    }

    public List<ItemResponseDTO> listarTodos() {
        List<Item> itens = itemRepository.findByAtivoTrue();

        Map<Long, BigDecimal> lucros99PorLoja =
                carregarLucros99PorLoja();

        return itens
                .stream()
                .map(item ->
                        toResponseDTO(
                                item,
                                lucros99PorLoja.get(
                                        item.getLoja().getId()
                                )
                        )
                )
                .toList();
    }

    public List<ItemResponseDTO> listarPorLoja(Long lojaId) {
        List<Item> itens =
                itemRepository.findByLojaIdAndAtivoTrue(lojaId);

        BigDecimal lucro99 =
                configuracaoRepository
                        .findByLojaIdAndPlataforma(
                                lojaId,
                                Plataforma.FOOD99
                        )
                        .filter(config ->
                                Boolean.TRUE.equals(config.getAtivo())
                        )
                        .map(
                                LojaConfiguracaoPlataforma::getPercentualLucro
                        )
                        .orElse(null);

        return itens
                .stream()
                .map(item ->
                        toResponseDTO(item, lucro99)
                )
                .toList();
    }

    public ItemResponseDTO criar(ItemRequestDTO dto) {
        Loja loja = lojaRepository.findById(dto.getLojaId())
                .orElseThrow(() -> new RuntimeException("Loja não encontrada"));

        Item item = new Item();
        item.setLoja(loja);
        item.setNomeItem(dto.getNomeItem());
        item.setCmv(dto.getCmv());
        item.setPrecoVendaInicial(dto.getPrecoVendaInicial());
        item.setRendimento(dto.getRendimento());
        item.setObservacao(dto.getObservacao());
        item.setAtivo(true);
        item.setCriadoEm(LocalDateTime.now());
        item.setAtualizadoEm(LocalDateTime.now());

        Item itemSalvo = itemRepository.save(item);
        registrarCmv(itemSalvo, null, com.precificacao.precificacao.cmv.CmvHistorico.CADASTRO);
        return toResponseDTO(itemSalvo);
    }

    public ItemResponseDTO salvarPrecoVendaAtual(Long itemId, SalvarPrecoVendaRequestDTO dto) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new RuntimeException("Item não encontrado"));

        item.setPrecoVendaAtual(dto.getPrecoVendaAtual());
        item.setDataPrecificacao(LocalDateTime.now());
        item.setAtualizadoEm(LocalDateTime.now());

        Item itemSalvo = itemRepository.save(item);
        return toResponseDTO(itemSalvo);
    }

    public ImportacaoItensResponseDTO importarPlanilha(Long lojaId, MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new RuntimeException("Arquivo não enviado");
        }

        String nomeArquivo = arquivo.getOriginalFilename();
        if (nomeArquivo == null || !nomeArquivo.toLowerCase().endsWith(".xlsx")) {
            throw new RuntimeException("Envie um arquivo .xlsx válido");
        }

        Loja loja = lojaRepository.findById(lojaId)
                .orElseThrow(() -> new RuntimeException("Loja não encontrada"));

        int totalLinhasLidas = 0;
        int itensImportados = 0;
        int itensAtualizados = 0;
        int linhasIgnoradas = 0;

        // itens que já existem na loja: pelo código (coluna C da planilha de custos) e pelo nome
        Map<Long, Item> porId = new java.util.HashMap<>();
        Map<String, List<Item>> porNome = new java.util.HashMap<>();
        for (Item existente : itemRepository.findByLojaIdAndAtivoTrue(lojaId)) {
            porId.put(existente.getId(), existente);
            porNome.computeIfAbsent(NomesParecidos.normalizar(existente.getNomeItem()), k -> new java.util.ArrayList<>())
                    .add(existente);
        }

        try (InputStream inputStream = arquivo.getInputStream();
             Workbook workbook = new XSSFWorkbook(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);

            if (sheet.getPhysicalNumberOfRows() <= 1) {
                throw new RuntimeException("A planilha não possui dados para importação");
            }

            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);

                if (row == null) {
                    continue;
                }

                totalLinhasLidas++;

                String nomeItem = obterTextoCelula(row.getCell(0)).trim();
                BigDecimal cmv = obterBigDecimalCelula(row.getCell(1));
                BigDecimal codigo = obterBigDecimalCelula(row.getCell(2));

                boolean linhaVazia = nomeItem.isBlank() && cmv == null;
                if (linhaVazia) {
                    linhasIgnoradas++;
                    continue;
                }

                if (cmv == null || cmv.compareTo(BigDecimal.ZERO) < 0) {
                    linhasIgnoradas++; // sem custo preenchido: não mexe no item
                    continue;
                }

                // 1) pelo código escondido da planilha de custos; 2) pelo nome (ignorando acento/maiúscula)
                Item existente = codigo != null ? porId.get(codigo.longValue()) : null;
                if (existente == null && !nomeItem.isBlank()) {
                    List<Item> mesmos = porNome.get(NomesParecidos.normalizar(nomeItem));
                    if (mesmos != null && mesmos.size() == 1) {
                        existente = mesmos.get(0);
                    }
                }

                if (existente != null) {
                    java.math.BigDecimal antes = existente.getCmv();
                    existente.setCmv(cmv.setScale(2, RoundingMode.HALF_UP));
                    existente.setAtualizadoEm(LocalDateTime.now());
                    itemRepository.save(existente);
                    registrarCmv(existente, antes, com.precificacao.precificacao.cmv.CmvHistorico.PLANILHA);
                    itensAtualizados++;
                    continue;
                }

                if (nomeItem.isBlank()) {
                    linhasIgnoradas++;
                    continue;
                }

                Item item = new Item();
                item.setLoja(loja);
                item.setNomeItem(nomeItem.length() > 150 ? nomeItem.substring(0, 150) : nomeItem);
                item.setCmv(cmv);
                item.setPrecoVendaInicial(null);
                item.setRendimento(null);
                item.setObservacao(null);
                item.setPrecoVendaAtual(null);
                item.setDataPrecificacao(null);
                item.setAtivo(true);
                item.setCriadoEm(LocalDateTime.now());
                item.setAtualizadoEm(LocalDateTime.now());

                item = itemRepository.save(item);
                registrarCmv(item, null, com.precificacao.precificacao.cmv.CmvHistorico.PLANILHA);
                porId.put(item.getId(), item);
                porNome.computeIfAbsent(NomesParecidos.normalizar(item.getNomeItem()), k -> new java.util.ArrayList<>())
                        .add(item);
                itensImportados++;
            }

        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Erro ao processar a planilha");
        }

        ImportacaoItensResponseDTO response = new ImportacaoItensResponseDTO();
        response.setTotalLinhasLidas(totalLinhasLidas);
        response.setItensImportados(itensImportados);
        response.setItensAtualizados(itensAtualizados);
        response.setLinhasIgnoradas(linhasIgnoradas);
        response.setMensagem("Importação concluída: " + itensAtualizados + " custo(s) atualizado(s), "
                + itensImportados + " item(ns) novo(s), " + linhasIgnoradas + " linha(s) ignorada(s)");
        return response;
    }

    public static String obterTextoCelula(Cell cell) {
        if (cell == null) {
            return "";
        }

        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield cell.getStringCellValue();
                } catch (Exception e) {
                    try {
                        yield BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
                    } catch (Exception ex) {
                        yield "";
                    }
                }
            }
            default -> "";
        };
    }

    public static BigDecimal obterBigDecimalCelula(Cell cell) {
        if (cell == null) {
            return null;
        }

        try {
            return switch (cell.getCellType()) {
                case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue());
                case STRING -> {
                    String valor = cell.getStringCellValue();
                    if (valor == null || valor.trim().isBlank()) {
                        yield null;
                    }
                    String normalizado = valor.trim().replace(",", ".");
                    yield new BigDecimal(normalizado);
                }
                case FORMULA -> BigDecimal.valueOf(cell.getNumericCellValue());
                default -> null;
            };
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal calcularCmvPercentual(
        BigDecimal cmv,
        BigDecimal precoVenda
    ) {
        if (
                cmv == null ||
                precoVenda == null ||
                precoVenda.compareTo(BigDecimal.ZERO) <= 0
        ) {
            return null;
        }

        return cmv
                .multiply(BigDecimal.valueOf(100))
                .divide(precoVenda, 2, RoundingMode.HALF_UP);
    }

    public ItemResponseDTO salvarPrecoVendaPorPlataforma(
        Long itemId,
        Plataforma plataforma,
        SalvarPrecoVendaRequestDTO dto
    ) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() ->
                        new RuntimeException("Item não encontrado")
                );

        switch (plataforma) {
            case IFOOD ->
                    item.setPrecoVendaAtualIfood(
                            dto.getPrecoVendaAtual()
                    );

            case FOOD99 ->
                    item.setPrecoVendaAtual99Food(
                            dto.getPrecoVendaAtual()
                    );

            default ->
                    throw new RuntimeException(
                            "Plataforma não suportada para preço de venda"
                    );
        }

        item.setDataPrecificacao(LocalDateTime.now());
        item.setAtualizadoEm(LocalDateTime.now());

        Item itemSalvo = itemRepository.save(item);

        return toResponseDTO(itemSalvo);
    }

    private ItemResponseDTO toResponseDTO(Item item, BigDecimal lucro99Food) {
        ItemResponseDTO dto = new ItemResponseDTO();
        dto.setId(item.getId());
        dto.setLojaId(item.getLoja().getId());
        dto.setNomeLoja(item.getLoja().getNome());
        dto.setNomeItem(item.getNomeItem());
        dto.setCmv(item.getCmv());
        dto.setPrecoVendaInicial(item.getPrecoVendaInicial());
        dto.setRendimento(item.getRendimento());
        dto.setObservacao(item.getObservacao());
        dto.setPrecoVendaAtual(item.getPrecoVendaAtual());
        dto.setPrecoVendaAtualIfood(item.getPrecoVendaAtualIfood());
        dto.setPrecoVendaAtual99Food(item.getPrecoVendaAtual99Food());

        dto.setCmvPercentualIfood(
                calcularCmvPercentual(
                        item.getCmv(),
                        item.getPrecoVendaAtualIfood()
                )
        );

        dto.setCmvPercentual99Food(
                calcularCmvPercentual(
                        item.getCmv(),
                        item.getPrecoVendaAtual99Food()
                )
        );

        dto.setLucratividadeIfood(
            item.getLoja().getPercentualLucro()
        );

        dto.setLucratividade99Food(
            lucro99Food
        );

        dto.setDataPrecificacao(item.getDataPrecificacao());
        dto.setAtivo(item.getAtivo());
        dto.setCriadoEm(item.getCriadoEm());
        dto.setAtualizadoEm(item.getAtualizadoEm());
        return dto;
    }

    private ItemResponseDTO toResponseDTO(Item item) {
        BigDecimal lucro99 =
            configuracaoRepository
                    .findByLojaIdAndPlataforma(
                            item.getLoja().getId(),
                            Plataforma.FOOD99
                    )
                    .filter(config ->
                            Boolean.TRUE.equals(config.getAtivo())
                    )
                    .map(
                            LojaConfiguracaoPlataforma::getPercentualLucro
                    )
                    .orElse(null);

        return toResponseDTO(item, lucro99);
    }

    public ItemResponseDTO atualizar(Long itemId, ItemRequestDTO dto) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new RuntimeException("Item não encontrado"));

        Loja loja = lojaRepository.findById(dto.getLojaId())
                .orElseThrow(() -> new RuntimeException("Loja não encontrada"));

        java.math.BigDecimal cmvAntes = item.getCmv();
        item.setLoja(loja);
        item.setNomeItem(dto.getNomeItem());
        item.setCmv(dto.getCmv());
        item.setPrecoVendaInicial(dto.getPrecoVendaInicial());
        item.setRendimento(dto.getRendimento());
        item.setObservacao(dto.getObservacao());
        item.setAtualizadoEm(LocalDateTime.now());

        Item itemSalvo = itemRepository.save(item);
        registrarCmv(itemSalvo, cmvAntes, com.precificacao.precificacao.cmv.CmvHistorico.MANUAL);
        return toResponseDTO(itemSalvo);
    }

    public void desativar(Long itemId) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new RuntimeException("Item não encontrado"));

        item.setAtivo(false);
        item.setAtualizadoEm(LocalDateTime.now());

        itemRepository.save(item);
    }

    private Map<Long, BigDecimal> carregarLucros99PorLoja() {
        return configuracaoRepository
                .findByPlataforma(Plataforma.FOOD99)
                .stream()
                .filter(config ->
                        Boolean.TRUE.equals(config.getAtivo())
                )
                .collect(
                        Collectors.toMap(
                                config -> config.getLoja().getId(),
                                LojaConfiguracaoPlataforma::getPercentualLucro,
                                (valor1, valor2) -> valor2
                        )
                );
    }

    /**
     * Planilha para o cliente preencher o custo: A = item, B = custo (já preenchido quando houver),
     * C = código do item (escondida; usada para devolver o custo ao item certo mesmo se o nome mudar).
     */
    public byte[] planilhaCustos(Long lojaId) {
        lojaRepository.findById(lojaId).orElseThrow(() -> new RuntimeException("Loja não encontrada"));
        List<Item> itens = new java.util.ArrayList<>(itemRepository.findByLojaIdAndAtivoTrue(lojaId));
        itens.sort((a, b) -> a.getNomeItem().compareToIgnoreCase(b.getNomeItem()));
        try (XSSFWorkbook wb = new XSSFWorkbook(); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Custos");
            CellStyle titulo = wb.createCellStyle();
            Font negrito = wb.createFont();
            negrito.setBold(true);
            titulo.setFont(negrito);
            titulo.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            titulo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle dinheiro = wb.createCellStyle();
            dinheiro.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));
            CellStyle preencher = wb.createCellStyle();
            preencher.cloneStyleFrom(dinheiro);
            preencher.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
            preencher.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            Row cab = sheet.createRow(0);
            String[] nomes = {"Item", "Custo (R$)", "Código (não mexer)"};
            for (int c = 0; c < nomes.length; c++) {
                Cell cell = cab.createCell(c);
                cell.setCellValue(nomes[c]);
                cell.setCellStyle(titulo);
            }
            int r = 1;
            for (Item i : itens) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(i.getNomeItem());
                Cell custo = row.createCell(1);
                if (i.getCmv() != null && i.getCmv().signum() > 0) {
                    custo.setCellValue(i.getCmv().doubleValue());
                }
                custo.setCellStyle(preencher);
                row.createCell(2).setCellValue(i.getId());
            }
            sheet.setColumnWidth(0, 50 * 256);
            sheet.setColumnWidth(1, 16 * 256);
            sheet.setColumnHidden(2, true);
            sheet.createFreezePane(0, 1);
            wb.write(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new RuntimeException("Erro ao gerar a planilha", e);
        }
    }

    /**
     * Planilha de exportação da loja: cada item com o CMV e, quando já precificado e salvo, o preço de venda em cada
     * plataforma, o % de CMV sobre o preço e a lucratividade configurada. Colunas da 99Food só quando houver preço salvo.
     */
    public byte[] exportarItens(Long lojaId) {
        Loja loja = lojaRepository.findById(lojaId).orElseThrow(() -> new RuntimeException("Loja não encontrada"));
        List<ItemResponseDTO> itens = new java.util.ArrayList<>(listarPorLoja(lojaId));
        itens.sort((a, b) -> a.getNomeItem().compareToIgnoreCase(b.getNomeItem()));
        boolean tem99 = itens.stream().anyMatch(i -> i.getPrecoVendaAtual99Food() != null);
        try (XSSFWorkbook wb = new XSSFWorkbook(); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Itens");
            CellStyle titulo = wb.createCellStyle();
            Font negrito = wb.createFont();
            negrito.setBold(true);
            titulo.setFont(negrito);
            titulo.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            titulo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            titulo.setWrapText(true);
            CellStyle dinheiro = wb.createCellStyle();
            dinheiro.setDataFormat(wb.createDataFormat().getFormat("\"R$\" #,##0.00"));
            CellStyle pct = wb.createCellStyle();
            pct.setDataFormat(wb.createDataFormat().getFormat("0.0%"));
            CellStyle data = wb.createCellStyle();
            data.setDataFormat(wb.createDataFormat().getFormat("dd/mm/yyyy hh:mm"));
            CellStyle negritoTexto = wb.createCellStyle();
            negritoTexto.setFont(negrito);

            Row topo = sheet.createRow(0);
            Cell t = topo.createCell(0);
            t.setCellValue(loja.getNome() + " · itens exportados em "
                    + java.time.LocalDateTime.now(java.time.ZoneId.of("America/Sao_Paulo"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
            t.setCellStyle(negritoTexto);

            List<String> nomes = new java.util.ArrayList<>(List.of("Item", "CMV (R$)", "Rendimento",
                    "Preço iFood (R$)", "CMV % iFood", "Lucratividade iFood"));
            if (tem99) {
                nomes.addAll(List.of("Preço 99Food (R$)", "CMV % 99Food", "Lucratividade 99Food"));
            }
            nomes.addAll(List.of("Precificado em", "Observação"));
            Row cab = sheet.createRow(2);
            for (int c = 0; c < nomes.size(); c++) {
                Cell cell = cab.createCell(c);
                cell.setCellValue(nomes.get(c));
                cell.setCellStyle(titulo);
            }
            int r = 3;
            for (ItemResponseDTO i : itens) {
                Row row = sheet.createRow(r++);
                int c = 0;
                row.createCell(c++).setCellValue(i.getNomeItem());
                numero(row, c++, i.getCmv(), dinheiro, false);
                numero(row, c++, i.getRendimento(), null, false);
                numero(row, c++, i.getPrecoVendaAtualIfood(), dinheiro, false);
                numero(row, c++, i.getCmvPercentualIfood(), pct, true);
                numero(row, c++, i.getPrecoVendaAtualIfood() == null ? null : i.getLucratividadeIfood(), pct, true);
                if (tem99) {
                    numero(row, c++, i.getPrecoVendaAtual99Food(), dinheiro, false);
                    numero(row, c++, i.getCmvPercentual99Food(), pct, true);
                    numero(row, c++, i.getPrecoVendaAtual99Food() == null ? null : i.getLucratividade99Food(), pct, true);
                }
                Cell d = row.createCell(c++);
                if (i.getDataPrecificacao() != null) {
                    d.setCellValue(i.getDataPrecificacao());
                    d.setCellStyle(data);
                }
                if (i.getObservacao() != null) {
                    row.createCell(c).setCellValue(i.getObservacao());
                }
            }
            sheet.setColumnWidth(0, 48 * 256);
            for (int c = 1; c < nomes.size() - 1; c++) {
                sheet.setColumnWidth(c, 16 * 256);
            }
            sheet.setColumnWidth(nomes.size() - 1, 40 * 256);
            sheet.createFreezePane(1, 3);
            if (!itens.isEmpty()) {
                sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(2, 2 + itens.size(), 0, nomes.size() - 1));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new RuntimeException("Erro ao gerar a planilha", e);
        }
    }

    /** Número na célula; percentuais vêm em pontos (24,5 = 24,5%) e viram fração para o formato de % do Excel. */
    private static void numero(Row row, int col, BigDecimal v, CellStyle estilo, boolean percentual) {
        Cell cell = row.createCell(col);
        if (v == null) {
            return;
        }
        cell.setCellValue(percentual ? v.doubleValue() / 100 : v.doubleValue());
        if (estilo != null) {
            cell.setCellStyle(estilo);
        }
    }
}
