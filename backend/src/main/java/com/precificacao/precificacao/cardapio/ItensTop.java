package com.precificacao.precificacao.cardapio;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Top 5 itens mais vendidos de cada loja do iFood. O iFood não dá vendas por item na API para quem não é PDV,
 * então a lista vem do Portal do Parceiro (Desempenho › Cardápio), lida pela tela e gravada aqui.
 *
 * Ranking pelo valor vendido no período (padrão: 30 dias). Sem o valor, estima quantidade × preço do cardápio.
 * "Por dia" = valor ÷ dias com venda no período (do financeiro do iFood), para loja que fecha um dia na semana
 * não sair com a média puxada para baixo. Participação = valor ÷ vendas de itens da loja no período.
 */
@Service
public class ItensTop {

    public static final int TOP = 5;

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ItensTop(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record Item(int posicao, String nome, Integer quantidade, BigDecimal valor, boolean valorEstimado,
                       BigDecimal valorDia, BigDecimal participacao) {
    }

    public record Loja(String merchantId, String nome, LocalDate inicio, LocalDate fim, OffsetDateTime lidoEm,
                       List<Item> itens) {
    }

    public record ItemLido(String nome, Integer quantidade, BigDecimal valor) {
    }

    public record Leitura(LocalDate inicio, LocalDate fim, List<ItemLido> itens) {
    }

    /** O item do top que bate com o nome do cardápio (sem acento, minúsculo, espaços normalizados). */
    public Optional<Item> doItem(String merchantId, String nome) {
        if (nome == null || nome.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("SELECT * FROM ifood_item_top WHERE merchant_id = ? AND chave = ? ORDER BY posicao LIMIT 1",
                ITEM, merchantId, chave(nome)).stream().findFirst();
    }

    private static final RowMapper<Item> ITEM = (rs, i) -> new Item(rs.getInt("posicao"), rs.getString("nome"),
            (Integer) rs.getObject("quantidade"), rs.getBigDecimal("valor"), rs.getBoolean("valor_estimado"),
            rs.getBigDecimal("valor_dia"), rs.getBigDecimal("participacao"));

    /** Todas as lojas monitoradas do iFood, com o top lido (ou sem, se ainda não foi lido). */
    public List<Loja> lojas() {
        Map<String, String> nomes = new LinkedHashMap<>();
        jdbc.query("SELECT merchant_id, COALESCE(NULLIF(nome, ''), merchant_id) FROM ifood_merchant ORDER BY 2",
                rs -> {
                    nomes.put(rs.getString(1), rs.getString(2));
                });
        Map<String, List<Item>> itens = new HashMap<>();
        Map<String, Object[]> meta = new HashMap<>();
        jdbc.query("SELECT * FROM ifood_item_top ORDER BY merchant_id, posicao", rs -> {
            String m = rs.getString("merchant_id");
            itens.computeIfAbsent(m, k -> new ArrayList<>()).add(ITEM.mapRow(rs, 0));
            meta.putIfAbsent(m, new Object[]{rs.getDate("inicio").toLocalDate(), rs.getDate("fim").toLocalDate(),
                    rs.getObject("lido_em", OffsetDateTime.class)});
        });
        List<Loja> out = new ArrayList<>();
        nomes.forEach((m, n) -> {
            Object[] x = meta.get(m);
            out.add(new Loja(m, n, x == null ? null : (LocalDate) x[0], x == null ? null : (LocalDate) x[1],
                    x == null ? null : (OffsetDateTime) x[2], itens.getOrDefault(m, List.of())));
        });
        return out;
    }

    /** Troca o top da loja pela leitura de agora. */
    @Transactional
    public Loja salvar(String merchantId, Leitura r, String usuario) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new IllegalArgumentException("Escolha a loja");
        }
        LocalDate hoje = LocalDate.now(clock);
        LocalDate fim = r.fim() == null ? hoje.minusDays(1) : r.fim();
        LocalDate inicio = r.inicio() == null ? fim.minusDays(29) : r.inicio();
        if (inicio.isAfter(fim) || fim.isAfter(hoje)) {
            throw new IllegalArgumentException("Período inválido");
        }
        if (r.itens() == null || r.itens().isEmpty()) {
            throw new IllegalArgumentException("Informe os itens lidos no Portal");
        }
        Map<String, BigDecimal> precos = precos(merchantId);
        record Calc(String nome, Integer qtd, BigDecimal valor, boolean estimado) {
        }
        List<Calc> calc = new ArrayList<>();
        for (ItemLido i : r.itens()) {
            if (i.nome() == null || i.nome().isBlank()) {
                continue;
            }
            BigDecimal valor = i.valor();
            boolean estimado = false;
            if (valor == null && i.quantidade() != null) {
                BigDecimal preco = precos.get(chave(i.nome()));
                if (preco != null) {
                    valor = preco.multiply(BigDecimal.valueOf(i.quantidade()));
                    estimado = true;
                }
            }
            calc.add(new Calc(i.nome().strip(), i.quantidade(), valor, estimado));
        }
        // pelo valor; sem valor, pela quantidade, depois dos que têm valor
        calc.sort(Comparator.comparing((Calc c) -> c.valor() == null ? 1 : 0)
                .thenComparing(c -> c.valor() == null ? BigDecimal.ZERO : c.valor(), Comparator.reverseOrder())
                .thenComparing(c -> c.qtd() == null ? 0 : c.qtd(), Comparator.reverseOrder()));
        int dias = diasComVenda(merchantId, inicio, fim);
        BigDecimal vendas = vendasItens(merchantId, inicio, fim);
        jdbc.update("DELETE FROM ifood_item_top WHERE merchant_id = ?", merchantId);
        int pos = 0;
        for (Calc c : calc) {
            if (pos == TOP) {
                break;
            }
            pos++;
            BigDecimal porDia = c.valor() == null ? null : c.valor().divide(BigDecimal.valueOf(dias), 2, RoundingMode.HALF_UP);
            BigDecimal part = c.valor() == null || vendas == null || vendas.signum() <= 0 ? null
                    : c.valor().divide(vendas, 4, RoundingMode.HALF_UP).min(BigDecimal.ONE);
            jdbc.update("""
                    INSERT INTO ifood_item_top (merchant_id, posicao, nome, chave, quantidade, valor, valor_estimado, valor_dia,
                        participacao, inicio, fim, fonte, lido_por, lido_em)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PORTAL', ?, ?)""",
                    merchantId, pos, c.nome(), chave(c.nome()), c.qtd(), c.valor(), c.estimado(), porDia, part,
                    Date.valueOf(inicio), Date.valueOf(fim), usuario, OffsetDateTime.now(clock));
        }
        return lojas().stream().filter(l -> l.merchantId().equals(merchantId)).findFirst()
                .orElse(new Loja(merchantId, merchantId, inicio, fim, OffsetDateTime.now(clock),
                        jdbc.query("SELECT * FROM ifood_item_top WHERE merchant_id = ? ORDER BY posicao", ITEM, merchantId)));
    }

    /** Preço de cada item no cardápio (pela chave do nome). */
    private Map<String, BigDecimal> precos(String merchantId) {
        Map<String, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT nome, preco FROM ifood_item_estado WHERE merchant_id = ? AND tipo = 'ITEM' AND preco IS NOT NULL",
                rs -> {
                    out.putIfAbsent(chave(rs.getString(1)), rs.getBigDecimal(2));
                }, merchantId);
        return out;
    }

    /** Dias com venda no período (financeiro do iFood); sem dado, os dias do período. */
    int diasComVenda(String merchantId, LocalDate inicio, LocalDate fim) {
        Integer n = jdbc.queryForObject("""
                SELECT count(DISTINCT dia) FROM ifood_fin_venda
                WHERE merchant_id = ? AND dia BETWEEN ? AND ? AND COALESCE(status, '') <> 'CANCELLED'""",
                Integer.class, merchantId, Date.valueOf(inicio), Date.valueOf(fim));
        return n == null || n == 0 ? (int) ChronoUnit.DAYS.between(inicio, fim) + 1 : n;
    }

    private BigDecimal vendasItens(String merchantId, LocalDate inicio, LocalDate fim) {
        return jdbc.queryForObject("""
                SELECT sum(itens) FROM ifood_fin_venda
                WHERE merchant_id = ? AND dia BETWEEN ? AND ? AND COALESCE(status, '') <> 'CANCELLED'""",
                BigDecimal.class, merchantId, Date.valueOf(inicio), Date.valueOf(fim));
    }

    /** "X-Bácon  Duplo " → "x-bacon duplo". */
    public static String chave(String nome) {
        if (nome == null) {
            return "";
        }
        return Normalizer.normalize(nome, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }
}
