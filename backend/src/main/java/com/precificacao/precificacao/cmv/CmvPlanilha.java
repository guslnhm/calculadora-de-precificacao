package com.precificacao.precificacao.cmv;

import com.precificacao.precificacao.reajuste.NomesParecidos;
import com.precificacao.precificacao.service.ItemService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Planilha de custos (A = nome, B = CMV, C = código do item, opcional): para cada linha, sugere o item da loja
 * (código, associação já confirmada antes, ou nome mais parecido). Nada é gravado até o usuário confirmar e salvar.
 */
@Service
public class CmvPlanilha {

    /** Nome igual (ou quase): já vem confirmada. */
    public static final double IGUAL = 0.97;
    /** Abaixo disso, a linha fica sem par. */
    public static final double PARECIDO = 0.6;

    private final JdbcTemplate jdbc;
    private final CmvHistorico historico;

    public CmvPlanilha(JdbcTemplate jdbc, CmvHistorico historico) {
        this.jdbc = jdbc;
        this.historico = historico;
    }

    public record ItemLoja(long id, String nome, BigDecimal cmv) {
    }

    /**
     * @param situacao IGUAL (já confirmada), PARECIDO (precisa de ok) ou SEM (sem par)
     * @param origem   CODIGO, MEMORIA (associação confirmada antes) ou NOME
     */
    public record Linha(int linha, String nome, BigDecimal cmv, Long itemId, String itemNome, BigDecimal cmvAtual,
                        BigDecimal nota, String situacao, String origem) {
    }

    public record Previa(List<Linha> linhas, int ignoradas, List<ItemLoja> itens, Map<String, Integer> resumo) {
    }

    public record Decisao(String nome, BigDecimal cmv, Long itemId, boolean criar) {
    }

    public record Resultado(int atualizados, int criados, int iguais) {
    }

    public Previa ler(long lojaId, InputStream arquivo) {
        List<ItemLoja> itens = itens(lojaId);
        Map<Long, ItemLoja> porId = new HashMap<>();
        itens.forEach(i -> porId.put(i.id(), i));
        Map<String, Long> memoria = new HashMap<>();
        jdbc.query("SELECT nome, item_id FROM item_planilha_alias WHERE loja_id = ?", rs -> {
            memoria.put(rs.getString(1), rs.getLong(2));
        }, lojaId);

        List<Linha> linhas = new ArrayList<>();
        int ignoradas = 0;
        try (Workbook wb = new XSSFWorkbook(arquivo)) {
            Sheet sheet = wb.getSheetAt(0);
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String nome = ItemService.obterTextoCelula(row.getCell(0)).strip();
                BigDecimal cmv = ItemService.obterBigDecimalCelula(row.getCell(1));
                BigDecimal codigo = ItemService.obterBigDecimalCelula(row.getCell(2));
                if (nome.isEmpty() && cmv == null) {
                    continue;
                }
                if (nome.isEmpty() || cmv == null || cmv.signum() < 0) {
                    ignoradas++;   // sem nome ou sem custo: não mexe em nada
                    continue;
                }
                cmv = cmv.setScale(2, RoundingMode.HALF_UP);
                linhas.add(sugerir(r + 1, nome, cmv, codigo, porId, memoria, itens));
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Não consegui ler a planilha: envie um .xlsx com A = nome e B = CMV");
        }
        Map<String, Integer> resumo = new LinkedHashMap<>();
        resumo.put("linhas", linhas.size());
        resumo.put("iguais", (int) linhas.stream().filter(l -> "IGUAL".equals(l.situacao())).count());
        resumo.put("parecidas", (int) linhas.stream().filter(l -> "PARECIDO".equals(l.situacao())).count());
        resumo.put("semPar", (int) linhas.stream().filter(l -> "SEM".equals(l.situacao())).count());
        return new Previa(linhas, ignoradas, itens, resumo);
    }

    static Linha sugerir(int linha, String nome, BigDecimal cmv, BigDecimal codigo, Map<Long, ItemLoja> porId,
                         Map<String, Long> memoria, List<ItemLoja> itens) {
        ItemLoja porCodigo = codigo == null ? null : porId.get(codigo.longValue());
        if (porCodigo != null) {
            return new Linha(linha, nome, cmv, porCodigo.id(), porCodigo.nome(), porCodigo.cmv(), BigDecimal.ONE, "IGUAL", "CODIGO");
        }
        Long lembrado = memoria.get(NomesParecidos.normalizar(nome));
        if (lembrado != null && porId.containsKey(lembrado)) {
            ItemLoja i = porId.get(lembrado);
            return new Linha(linha, nome, cmv, i.id(), i.nome(), i.cmv(), BigDecimal.ONE, "IGUAL", "MEMORIA");
        }
        ItemLoja melhor = null;
        double nota = 0;
        for (ItemLoja i : itens) {
            double n = NomesParecidos.semelhanca(nome, i.nome());
            if (n > nota) {
                nota = n;
                melhor = i;
            }
        }
        if (melhor == null || nota < PARECIDO) {
            return new Linha(linha, nome, cmv, null, null, null, BigDecimal.valueOf(nota).setScale(2, RoundingMode.HALF_UP),
                    "SEM", "NOME");
        }
        return new Linha(linha, nome, cmv, melhor.id(), melhor.nome(), melhor.cmv(),
                BigDecimal.valueOf(nota).setScale(2, RoundingMode.HALF_UP), nota >= IGUAL ? "IGUAL" : "PARECIDO", "NOME");
    }

    /** Grava as linhas confirmadas: CMV dos itens (com histórico), itens novos e as associações para a próxima vez. */
    @Transactional
    public Resultado salvar(long lojaId, List<Decisao> decisoes) {
        Map<Long, ItemLoja> porId = new HashMap<>();
        itens(lojaId).forEach(i -> porId.put(i.id(), i));
        int atualizados = 0, criados = 0, iguais = 0;
        for (Decisao d : decisoes) {
            if (d.cmv() == null || d.cmv().signum() < 0 || d.nome() == null || d.nome().isBlank()) {
                continue;
            }
            BigDecimal cmv = d.cmv().setScale(2, RoundingMode.HALF_UP);
            if (d.itemId() != null) {
                ItemLoja i = porId.get(d.itemId());
                if (i == null) {
                    throw new IllegalArgumentException("O item " + d.itemId() + " não é desta loja");
                }
                if (i.cmv() != null && i.cmv().compareTo(cmv) == 0) {
                    iguais++;
                } else {
                    jdbc.update("UPDATE itens SET cmv = ?, atualizado_em = now() WHERE id = ?", cmv, i.id());
                    historico.registrar(i.id(), cmv, i.cmv(), CmvHistorico.PLANILHA);
                    atualizados++;
                }
                String alias = NomesParecidos.normalizar(d.nome());
                if (!alias.isEmpty() && !alias.equals(NomesParecidos.normalizar(i.nome()))) {
                    jdbc.update("""
                            INSERT INTO item_planilha_alias (loja_id, nome, item_id) VALUES (?, ?, ?)
                            ON CONFLICT (loja_id, nome) DO UPDATE SET item_id = EXCLUDED.item_id, criado_em = now()""",
                            lojaId, alias.length() > 200 ? alias.substring(0, 200) : alias, i.id());
                }
            } else if (d.criar()) {
                String nome = d.nome().strip();
                Long id = jdbc.queryForObject("""
                        INSERT INTO itens (loja_id, nome_item, cmv, ativo, comercializado, criado_em, atualizado_em)
                        VALUES (?, ?, ?, true, true, now(), now()) RETURNING id""", Long.class,
                        lojaId, nome.length() > 150 ? nome.substring(0, 150) : nome, cmv);
                historico.registrar(id, cmv, null, CmvHistorico.PLANILHA);
                criados++;
            }
        }
        return new Resultado(atualizados, criados, iguais);
    }

    private List<ItemLoja> itens(long lojaId) {
        return jdbc.query("SELECT id, nome_item, cmv FROM itens WHERE loja_id = ? AND ativo ORDER BY lower(nome_item)",
                (rs, i) -> new ItemLoja(rs.getLong(1), rs.getString(2), CmvService.semCusto(rs.getBigDecimal(3))), lojaId);
    }
}
