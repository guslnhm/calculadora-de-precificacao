package com.precificacao.precificacao.painel;

import com.precificacao.precificacao.painel.LeitorKpis.Dia;
import com.precificacao.precificacao.painel.LeitorKpis.Hora;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class PainelRepository {

    private final JdbcTemplate jdbc;

    public PainelRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ----------------------------------------------------------------- dias

    @Transactional
    public void salvarDias(String merchantId, Collection<Dia> dias, Map<LocalDate, Integer> novos, OffsetDateTime agora) {
        for (Dia d : dias) {
            jdbc.update("""
                    INSERT INTO painel_dia (merchant_id, dia, pedidos, cancelados, gmv, gmv_cancelado, novos_clientes,
                        incentivo_loja, tempo_entrega, tempo_preparo, atraso, coletado_em, taxa_entrega)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                    ON CONFLICT (merchant_id, dia) DO UPDATE SET pedidos = EXCLUDED.pedidos, cancelados = EXCLUDED.cancelados,
                        gmv = EXCLUDED.gmv, gmv_cancelado = EXCLUDED.gmv_cancelado,
                        novos_clientes = COALESCE(EXCLUDED.novos_clientes, painel_dia.novos_clientes),
                        incentivo_loja = EXCLUDED.incentivo_loja, tempo_entrega = EXCLUDED.tempo_entrega,
                        tempo_preparo = EXCLUDED.tempo_preparo, atraso = EXCLUDED.atraso, coletado_em = EXCLUDED.coletado_em,
                        taxa_entrega = EXCLUDED.taxa_entrega
                    """, merchantId, Date.valueOf(d.dia), d.pedidos, d.cancelados, d.gmv, d.gmvCancelado,
                    novos.get(d.dia), d.incentivoLoja, d.tempoEntrega, d.tempoPreparo, d.atraso, agora,
                    d.pedidos == 0 && d.taxaEntrega == null ? BigDecimal.ZERO : d.taxaEntrega);
        }
    }

    public long pedidosNoPeriodo(String merchantId, LocalDate de, LocalDate ate) {
        Long n = jdbc.queryForObject("SELECT COALESCE(sum(pedidos + cancelados), 0) FROM painel_dia "
                + "WHERE merchant_id = ? AND dia BETWEEN ? AND ?", Long.class, merchantId, Date.valueOf(de), Date.valueOf(ate));
        return n == null ? 0 : n;
    }

    /** Pedidos + cancelados de todas as lojas no dia (0 = o iFood ainda não liberou o dia). */
    public long pedidosDoDia(LocalDate dia) {
        Long n = jdbc.queryForObject("SELECT COALESCE(sum(pedidos + cancelados), 0) FROM painel_dia WHERE dia = ?",
                Long.class, Date.valueOf(dia));
        return n == null ? 0 : n;
    }

    /** Pedidos + cancelados de cada loja no dia (só lojas com linha gravada). */
    public Map<String, Integer> movimentoPorLoja(LocalDate dia) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        jdbc.query("SELECT merchant_id, pedidos + cancelados FROM painel_dia WHERE dia = ?",
                rs -> {
                    out.put(rs.getString(1), rs.getInt(2));
                }, Date.valueOf(dia));
        return out;
    }

    /**
     * Lojas que vieram zeradas no dia mas costumam vender nele: venderam no mesmo dia da semana anterior e em
     * pelo menos 3 dos 7 dias antes. Sinal de que o iFood ainda não liberou o dia inteiro para elas.
     */
    public List<String> zeradasSuspeitas(LocalDate dia) {
        return jdbc.queryForList("""
                SELECT d.merchant_id FROM painel_dia d
                WHERE d.dia = ? AND d.pedidos + d.cancelados = 0
                  AND EXISTS (SELECT 1 FROM painel_dia s WHERE s.merchant_id = d.merchant_id AND s.dia = ? AND s.pedidos > 0)
                  AND (SELECT count(*) FROM painel_dia a WHERE a.merchant_id = d.merchant_id
                         AND a.dia BETWEEN ? AND ? AND a.pedidos > 0) >= 3
                ORDER BY d.merchant_id""", String.class,
                Date.valueOf(dia), Date.valueOf(dia.minusDays(7)), Date.valueOf(dia.minusDays(7)), Date.valueOf(dia.minusDays(1)));
    }

    /** Números (pedidos + cancelados por loja) que foram no resumo do dia. */
    public Map<String, Integer> resumoEnviado(LocalDate dia) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        jdbc.query("SELECT merchant_id, movimento FROM painel_resumo_enviado WHERE dia = ?",
                rs -> {
                    out.put(rs.getString(1), rs.getInt(2));
                }, Date.valueOf(dia));
        return out;
    }

    public void salvarResumoEnviado(LocalDate dia, Map<String, Integer> movimento, OffsetDateTime agora) {
        jdbc.update("DELETE FROM painel_resumo_enviado WHERE dia = ?", Date.valueOf(dia));
        movimento.forEach((m, n) -> jdbc.update(
                "INSERT INTO painel_resumo_enviado (dia, merchant_id, movimento, enviado_em) VALUES (?, ?, ?, ?)",
                Date.valueOf(dia), m, n, agora));
    }

    /** Já há números do dia coletados a partir de "desde"? */
    public boolean coletouDiaDesde(LocalDate dia, OffsetDateTime desde) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM painel_dia WHERE dia = ? AND coletado_em >= ?", Integer.class,
                Date.valueOf(dia), desde);
        return n != null && n > 0;
    }

    public LocalDate primeiroDia(String merchantId) {
        return jdbc.query("SELECT min(dia) FROM painel_dia WHERE merchant_id = ?",
                rs -> rs.next() && rs.getDate(1) != null ? rs.getDate(1).toLocalDate() : null, merchantId);
    }

    public record LinhaDia(String merchantId, LocalDate dia, int pedidos, int cancelados, BigDecimal gmv,
                           BigDecimal gmvCancelado, Integer novosClientes, BigDecimal incentivoLoja,
                           BigDecimal tempoEntrega, BigDecimal tempoPreparo, BigDecimal atraso) {
    }

    public List<LinhaDia> dias(String merchantId, LocalDate de, LocalDate ate) {
        String sql = "SELECT * FROM painel_dia WHERE dia BETWEEN ? AND ?" + (merchantId == null ? "" : " AND merchant_id = ?")
                + " ORDER BY merchant_id, dia";
        Object[] args = merchantId == null ? new Object[]{Date.valueOf(de), Date.valueOf(ate)}
                : new Object[]{Date.valueOf(de), Date.valueOf(ate), merchantId};
        return jdbc.query(sql, (rs, i) -> new LinhaDia(rs.getString("merchant_id"), rs.getDate("dia").toLocalDate(),
                rs.getInt("pedidos"), rs.getInt("cancelados"), rs.getBigDecimal("gmv"), rs.getBigDecimal("gmv_cancelado"),
                (Integer) rs.getObject("novos_clientes"), rs.getBigDecimal("incentivo_loja"),
                rs.getBigDecimal("tempo_entrega"), rs.getBigDecimal("tempo_preparo"), rs.getBigDecimal("atraso")), args);
    }

    /** Dias de várias lojas (lista vazia: nada). */
    public List<LinhaDia> diasDe(java.util.Collection<String> merchants, LocalDate de, LocalDate ate) {
        if (merchants.isEmpty()) {
            return List.of();
        }
        List<Object> args = new ArrayList<>(List.of(Date.valueOf(de), Date.valueOf(ate)));
        args.addAll(merchants);
        return jdbc.query("SELECT * FROM painel_dia WHERE dia BETWEEN ? AND ? AND merchant_id IN ("
                        + String.join(",", java.util.Collections.nCopies(merchants.size(), "?")) + ") ORDER BY merchant_id, dia",
                (rs, i) -> new LinhaDia(rs.getString("merchant_id"), rs.getDate("dia").toLocalDate(),
                        rs.getInt("pedidos"), rs.getInt("cancelados"), rs.getBigDecimal("gmv"), rs.getBigDecimal("gmv_cancelado"),
                        (Integer) rs.getObject("novos_clientes"), rs.getBigDecimal("incentivo_loja"),
                        rs.getBigDecimal("tempo_entrega"), rs.getBigDecimal("tempo_preparo"), rs.getBigDecimal("atraso")),
                args.toArray());
    }

    // ----------------------------------------------------------------- curva

    @Transactional
    public void salvarCurva(String merchantId, List<Hora> horas, int semanas, OffsetDateTime agora) {
        jdbc.update("DELETE FROM painel_curva_hora WHERE merchant_id = ?", merchantId);
        BigDecimal s = BigDecimal.valueOf(Math.max(1, semanas));
        for (Hora h : horas) {
            jdbc.update("""
                    INSERT INTO painel_curva_hora (merchant_id, dia_semana, hora, gmv_medio, pedidos_medio, semanas, atualizado_em)
                    VALUES (?,?,?,?,?,?,?)
                    ON CONFLICT (merchant_id, dia_semana, hora) DO UPDATE SET gmv_medio = EXCLUDED.gmv_medio,
                        pedidos_medio = EXCLUDED.pedidos_medio, semanas = EXCLUDED.semanas, atualizado_em = EXCLUDED.atualizado_em
                    """, merchantId, h.diaSemana(), h.hora(), h.gmv().divide(s, 2, RoundingMode.HALF_UP),
                    BigDecimal.valueOf(h.pedidos()).divide(s, 2, RoundingMode.HALF_UP), semanas, agora);
        }
    }

    public Map<String, Map<Perdas.ChaveHora, BigDecimal>> curvas() {
        Map<String, Map<Perdas.ChaveHora, BigDecimal>> out = new HashMap<>();
        jdbc.query("SELECT merchant_id, dia_semana, hora, gmv_medio FROM painel_curva_hora", rs -> {
            out.computeIfAbsent(rs.getString(1), k -> new HashMap<>())
                    .put(new Perdas.ChaveHora(rs.getInt(2), rs.getInt(3)), rs.getBigDecimal(4));
        });
        return out;
    }

    public OffsetDateTime curvaAtualizadaEm(String merchantId) {
        return jdbc.query("SELECT max(atualizado_em) FROM painel_curva_hora WHERE merchant_id = ?",
                rs -> rs.next() ? rs.getObject(1, OffsetDateTime.class) : null, merchantId);
    }

    // ----------------------------------------------------------------- coleta

    public void coletaOk(String merchantId, OffsetDateTime agora, boolean historicoOk) {
        jdbc.update("""
                INSERT INTO painel_coleta (merchant_id, ultima_coleta, historico_ok) VALUES (?,?,?)
                ON CONFLICT (merchant_id) DO UPDATE SET ultima_coleta = EXCLUDED.ultima_coleta,
                    historico_ok = painel_coleta.historico_ok OR EXCLUDED.historico_ok, ultimo_erro = NULL, erro_em = NULL
                """, merchantId, agora, historicoOk);
    }

    public void coletaErro(String merchantId, String erro, OffsetDateTime agora) {
        jdbc.update("""
                INSERT INTO painel_coleta (merchant_id, ultimo_erro, erro_em) VALUES (?,?,?)
                ON CONFLICT (merchant_id) DO UPDATE SET ultimo_erro = EXCLUDED.ultimo_erro, erro_em = EXCLUDED.erro_em
                """, merchantId, erro == null ? null : erro.substring(0, Math.min(erro.length(), 500)), agora);
    }

    public boolean historicoOk(String merchantId) {
        Boolean b = jdbc.query("SELECT historico_ok FROM painel_coleta WHERE merchant_id = ?",
                rs -> rs.next() ? rs.getBoolean(1) : Boolean.FALSE, merchantId);
        return Boolean.TRUE.equals(b);
    }

    public List<Map<String, Object>> situacaoColeta() {
        return jdbc.queryForList("""
                SELECT m.merchant_id, m.nome, c.ultima_coleta, c.ultimo_erro, c.erro_em, c.historico_ok,
                       (SELECT min(dia) FROM painel_dia d WHERE d.merchant_id = m.merchant_id) AS desde,
                       (SELECT max(dia) FROM painel_dia d WHERE d.merchant_id = m.merchant_id) AS ate
                FROM ifood_merchant m LEFT JOIN painel_coleta c ON c.merchant_id = m.merchant_id
                WHERE m.ativo ORDER BY m.nome
                """);
    }

    // ----------------------------------------------------------------- incidentes (perdas)

    public record Intervalo(String merchantId, OffsetDateTime inicio, OffsetDateTime fim) {
    }

    /** Incidentes (loja fechada/pausada) que se sobrepõem ao período; os abertos terminam em "agora". */
    public List<Intervalo> incidentes(OffsetDateTime de, OffsetDateTime ate, OffsetDateTime agora) {
        return jdbc.query("""
                SELECT merchant_id, inicio, COALESCE(fim, ?) AS fim FROM ifood_incidente
                WHERE inicio < ? AND COALESCE(fim, ?) > ? ORDER BY merchant_id, inicio
                """, (rs, i) -> new Intervalo(rs.getString(1), rs.getObject(2, OffsetDateTime.class),
                rs.getObject(3, OffsetDateTime.class)), agora, ate, agora, de);
    }

    // ----------------------------------------------------------------- histórico do BI

    @Transactional
    public int salvarBi(List<Map<String, Object>> linhas, OffsetDateTime agora) {
        int n = 0;
        for (Map<String, Object> r : linhas) {
            n += jdbc.update("""
                    INSERT INTO painel_bi_periodo (id_financeiro, id_operacao, plataforma, operacao, loja, periodo_tipo,
                        data_inicio, data_fim, qtd_pedidos, valor_itens, ticket_medio, incentivos_ifood, incentivos_loja,
                        valor_bruto, valor_liquido, repasse, taxa_repasse, conversao, novos_clientes, tempo_entrega,
                        qtd_cancelamentos, tempo_aberto, importado_em, alteracao_cardapio, recebido_via_loja,
                        repassado_plataforma)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    ON CONFLICT (id_financeiro) DO UPDATE SET id_operacao = EXCLUDED.id_operacao,
                        plataforma = EXCLUDED.plataforma, operacao = EXCLUDED.operacao, loja = EXCLUDED.loja,
                        periodo_tipo = EXCLUDED.periodo_tipo, data_inicio = EXCLUDED.data_inicio, data_fim = EXCLUDED.data_fim,
                        qtd_pedidos = EXCLUDED.qtd_pedidos, valor_itens = EXCLUDED.valor_itens,
                        ticket_medio = EXCLUDED.ticket_medio, incentivos_ifood = EXCLUDED.incentivos_ifood,
                        incentivos_loja = EXCLUDED.incentivos_loja, valor_bruto = EXCLUDED.valor_bruto,
                        valor_liquido = EXCLUDED.valor_liquido, repasse = EXCLUDED.repasse,
                        taxa_repasse = EXCLUDED.taxa_repasse, conversao = EXCLUDED.conversao,
                        novos_clientes = EXCLUDED.novos_clientes, tempo_entrega = EXCLUDED.tempo_entrega,
                        qtd_cancelamentos = EXCLUDED.qtd_cancelamentos, tempo_aberto = EXCLUDED.tempo_aberto,
                        importado_em = EXCLUDED.importado_em, alteracao_cardapio = EXCLUDED.alteracao_cardapio,
                        recebido_via_loja = EXCLUDED.recebido_via_loja, repassado_plataforma = EXCLUDED.repassado_plataforma
                    """, r.get("id_financeiro"), r.get("id_operacao"), r.get("plataforma"), r.get("operacao"),
                    r.get("loja"), r.get("periodo_tipo"), r.get("data_inicio"), r.get("data_fim"), r.get("qtd_pedidos"),
                    r.get("valor_itens"), r.get("ticket_medio"), r.get("incentivos_ifood"), r.get("incentivos_loja"),
                    r.get("valor_bruto"), r.get("valor_liquido"), r.get("repasse"), r.get("taxa_repasse"),
                    r.get("conversao"), r.get("novos_clientes"), r.get("tempo_entrega"), r.get("qtd_cancelamentos"),
                    r.get("tempo_aberto"), agora, Boolean.TRUE.equals(r.get("alteracao_cardapio")),
                    r.get("recebido_via_loja"), r.get("repassado_plataforma"));
        }
        return n;
    }

    public record Alias(int idOperacao, String shortId, String nomeOrigem) {
    }

    @Transactional
    public void salvarAliases(List<Alias> aliases) {
        jdbc.update("DELETE FROM painel_operacao_alias");
        for (Alias a : aliases) {
            jdbc.update("""
                    INSERT INTO painel_operacao_alias (id_operacao, short_id, nome_origem) VALUES (?,?,?)
                    ON CONFLICT (id_operacao, short_id) DO UPDATE SET nome_origem = EXCLUDED.nome_origem
                    """, a.idOperacao(), a.shortId() == null ? "" : a.shortId(), a.nomeOrigem());
        }
    }

    public List<Alias> aliases() {
        return jdbc.query("SELECT id_operacao, short_id, nome_origem FROM painel_operacao_alias",
                (rs, i) -> new Alias(rs.getInt(1), rs.getString(2), rs.getString(3)));
    }

    public void salvarShortId(String merchantId, String shortId, OffsetDateTime agora) {
        jdbc.update("""
                INSERT INTO painel_short_id (merchant_id, short_id, atualizado_em) VALUES (?,?,?)
                ON CONFLICT (merchant_id) DO UPDATE SET short_id = EXCLUDED.short_id, atualizado_em = EXCLUDED.atualizado_em
                """, merchantId, shortId, agora);
    }

    /** short id -> merchant id. */
    public Map<String, String> shortIds() {
        Map<String, String> out = new HashMap<>();
        jdbc.query("SELECT short_id, merchant_id FROM painel_short_id", rs -> {
            out.put(rs.getString(1), rs.getString(2));
        });
        return out;
    }

    public boolean temShortId(String merchantId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM painel_short_id WHERE merchant_id = ?", Integer.class,
                merchantId);
        return n != null && n > 0;
    }

    public record OperacaoBi(int idOperacao, String plataforma, String operacao, String loja, String merchantId,
                             String metodo) {
    }

    /**
     * % de conclusão ("pronto") por loja iFood no intervalo: [pedidos concluídos com o dado, marcados como pronto].
     * Concluído = venda não cancelada; vendas ainda sem o dado (pronto NULL) ficam de fora.
     */
    public Map<String, int[]> prontos(java.util.Collection<String> merchants, LocalDate de, LocalDate ate) {
        Map<String, int[]> out = new HashMap<>();
        List<Object> args = new java.util.ArrayList<>(List.of(java.sql.Date.valueOf(de), java.sql.Date.valueOf(ate)));
        String filtro = "";
        if (merchants != null) {
            if (merchants.isEmpty()) {
                return out;
            }
            filtro = " AND merchant_id IN (" + String.join(",", java.util.Collections.nCopies(merchants.size(), "?")) + ")";
            args.addAll(merchants);
        }
        jdbc.query("SELECT merchant_id, count(*), count(*) FILTER (WHERE pronto) FROM ifood_fin_venda"
                + " WHERE dia BETWEEN ? AND ? AND status <> 'CANCELLED' AND pronto IS NOT NULL" + filtro
                + " GROUP BY merchant_id", rs -> {
            out.put(rs.getString(1), new int[]{rs.getInt(2), rs.getInt(3)});
        }, args.toArray());
        return out;
    }

    /**
     * Semanas (segunda-feira) com alteração de cardápio, por loja do painel:
     * - histórico da base antiga (só leitura): semanas marcadas e, para mês marcado sem nenhuma semana marcada nele,
     *   a primeira semana que começa no mês;
     * - marcações feitas no site (painel_alteracao_cardapio), que também podem desmarcar uma do histórico.
     * Cada marca tem a plataforma (IFOOD ou 99FOOD): a alteração do iFood e a da 99 são independentes.
     */
    static final String MARCAS_ALTERACAO = """
            WITH hist AS (
                SELECT COALESCE(v.merchant_id, 'bi:' || b.id_operacao) chave, b.data_inicio semana,
                       CASE WHEN b.plataforma = '99FOOD' THEN '99FOOD' ELSE 'IFOOD' END plataforma
                FROM painel_bi_periodo b LEFT JOIN painel_operacao_vinculo v ON v.id_operacao = b.id_operacao
                WHERE b.alteracao_cardapio AND b.periodo_tipo = 'SEMANAL'
                UNION
                SELECT COALESCE(v.merchant_id, 'bi:' || b.id_operacao) chave,
                       b.data_inicio + ((8 - extract(isodow FROM b.data_inicio)::int) % 7) semana,
                       CASE WHEN b.plataforma = '99FOOD' THEN '99FOOD' ELSE 'IFOOD' END plataforma
                FROM painel_bi_periodo b LEFT JOIN painel_operacao_vinculo v ON v.id_operacao = b.id_operacao
                WHERE b.alteracao_cardapio AND b.periodo_tipo = 'MENSAL'
                  AND NOT EXISTS (SELECT 1 FROM painel_bi_periodo w
                                  WHERE w.id_operacao = b.id_operacao AND w.periodo_tipo = 'SEMANAL' AND w.alteracao_cardapio
                                    AND w.data_inicio BETWEEN b.data_inicio - 6
                                        AND COALESCE(b.data_fim, (b.data_inicio + interval '1 month' - interval '1 day')::date))),
            marcas AS (
                SELECT h.chave, h.semana, h.plataforma FROM hist h
                WHERE NOT EXISTS (SELECT 1 FROM painel_alteracao_cardapio m
                                  WHERE m.chave = h.chave AND m.semana = h.semana AND m.plataforma = h.plataforma
                                    AND NOT m.marcado)
                UNION
                SELECT chave, semana, plataforma FROM painel_alteracao_cardapio WHERE marcado)
            """;

    /** Períodos (início) com alteração de cardápio da loja do painel e as plataformas de cada um (IFOOD, 99FOOD). */
    public Map<LocalDate, java.util.Set<String>> alteracoesCardapio(String chave, String tipo, LocalDate de, LocalDate ate) {
        String periodo = "MENSAL".equalsIgnoreCase(tipo) ? "date_trunc('month', semana)::date" : "semana";
        Map<LocalDate, java.util.Set<String>> out = new HashMap<>();
        jdbc.query(MARCAS_ALTERACAO + """
                SELECT DISTINCT %s, plataforma FROM marcas WHERE chave = ? AND %s BETWEEN ? AND ?""".formatted(periodo, periodo),
                rs -> {
                    out.computeIfAbsent(rs.getDate(1).toLocalDate(), k -> new java.util.TreeSet<>()).add(rs.getString(2));
                }, chave, java.sql.Date.valueOf(de), java.sql.Date.valueOf(ate));
        return out;
    }

    /** Última alteração de cardápio do iFood (início da semana) de cada loja até a data (novos mentorados, recordes). */
    public Map<String, LocalDate> ultimasAlteracoesCardapio(LocalDate ate) {
        Map<String, LocalDate> out = new HashMap<>();
        jdbc.query(MARCAS_ALTERACAO + "SELECT chave, max(semana) FROM marcas WHERE semana <= ? AND plataforma = 'IFOOD' GROUP BY 1", rs -> {
            out.put(rs.getString(1), rs.getDate(2).toLocalDate());
        }, java.sql.Date.valueOf(ate));
        return out;
    }

    /** Semanas com alteração de cardápio da loja na plataforma, no intervalo. */
    public List<LocalDate> semanasComAlteracao(String chave, LocalDate de, LocalDate ate, String plataforma) {
        return jdbc.queryForList(MARCAS_ALTERACAO
                        + "SELECT semana FROM marcas WHERE chave = ? AND semana BETWEEN ? AND ? AND plataforma = ? ORDER BY 1",
                LocalDate.class, chave, java.sql.Date.valueOf(de), java.sql.Date.valueOf(ate), plataforma);
    }

    /** Faturamento (gmv) e pedidos do iFood de todas as lojas, por dia (para comparar uma loja com a carteira). */
    public Map<LocalDate, BigDecimal[]> totaisPorDia(LocalDate de, LocalDate ate) {
        Map<LocalDate, BigDecimal[]> out = new java.util.TreeMap<>();
        jdbc.query("SELECT dia, COALESCE(sum(gmv), 0), COALESCE(sum(pedidos), 0) FROM painel_dia WHERE dia BETWEEN ? AND ? GROUP BY dia",
                rs -> {
                    out.put(rs.getDate(1).toLocalDate(), new BigDecimal[]{rs.getBigDecimal(2), rs.getBigDecimal(3)});
                }, Date.valueOf(de), Date.valueOf(ate));
        return out;
    }

    // ------------------------------------------------------- acompanhamento (novos mentorados)

    /** Dia exato de cada alteração (chave|semana → dia), quando a equipe informou. */
    public Map<String, LocalDate> diasAlteracao() {
        Map<String, LocalDate> out = new HashMap<>();
        jdbc.query("SELECT chave, semana, dia FROM painel_acompanhamento", rs -> {
            out.put(rs.getString(1) + "|" + rs.getDate(2).toLocalDate(), rs.getDate(3).toLocalDate());
        });
        return out;
    }

    public void salvarDiaAlteracao(String chave, LocalDate semana, LocalDate dia, String usuario) {
        jdbc.update("""
                INSERT INTO painel_acompanhamento (chave, semana, dia, atualizado_por, atualizado_em) VALUES (?, ?, ?, ?, now())
                ON CONFLICT (chave, semana) DO UPDATE SET dia = EXCLUDED.dia, atualizado_por = EXCLUDED.atualizado_por,
                    atualizado_em = now()""", chave, Date.valueOf(semana), Date.valueOf(dia), usuario);
    }

    public record SemanaAcomp(LocalDate inicio, Integer visitas, BigDecimal conversao, String decisao, String anotacao,
                              String atualizadoPor, OffsetDateTime atualizadoEm) {
    }

    public Map<LocalDate, SemanaAcomp> semanasAcomp(String chave) {
        Map<LocalDate, SemanaAcomp> out = new java.util.TreeMap<>();
        jdbc.query("SELECT * FROM painel_acompanhamento_semana WHERE chave = ?", rs -> {
            LocalDate ini = rs.getDate("inicio").toLocalDate();
            out.put(ini, new SemanaAcomp(ini, (Integer) rs.getObject("visitas"), rs.getBigDecimal("conversao"),
                    rs.getString("decisao"), rs.getString("anotacao"), rs.getString("atualizado_por"),
                    rs.getObject("atualizado_em", OffsetDateTime.class)));
        }, chave);
        return out;
    }

    /** Grava a semana do acompanhamento; campos null ficam como estavam (só os informados mudam). */
    public void salvarSemanaAcomp(String chave, LocalDate inicio, Integer visitas, BigDecimal conversao, boolean mudaPortal,
                                  String decisao, String anotacao, boolean mudaDecisao, String usuario) {
        jdbc.update("""
                INSERT INTO painel_acompanhamento_semana (chave, inicio, visitas, conversao, decisao, anotacao, atualizado_por, atualizado_em)
                VALUES (?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (chave, inicio) DO UPDATE SET
                    visitas = CASE WHEN ? THEN EXCLUDED.visitas ELSE painel_acompanhamento_semana.visitas END,
                    conversao = CASE WHEN ? THEN EXCLUDED.conversao ELSE painel_acompanhamento_semana.conversao END,
                    decisao = CASE WHEN ? THEN EXCLUDED.decisao ELSE painel_acompanhamento_semana.decisao END,
                    anotacao = CASE WHEN ? THEN EXCLUDED.anotacao ELSE painel_acompanhamento_semana.anotacao END,
                    atualizado_por = EXCLUDED.atualizado_por, atualizado_em = now()""",
                chave, Date.valueOf(inicio), visitas, conversao, decisao, anotacao, usuario,
                mudaPortal, mudaPortal, mudaDecisao, mudaDecisao);
    }

    /** Botão do boletim: marca ou desmarca a alteração de cardápio da loja na semana, na plataforma (IFOOD ou 99FOOD). */
    public void marcarAlteracaoCardapio(String chave, LocalDate semana, boolean marcado, String usuario, String plataforma) {
        jdbc.update("""
                INSERT INTO painel_alteracao_cardapio (chave, semana, plataforma, marcado, atualizado_por, atualizado_em)
                VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (chave, semana, plataforma) DO UPDATE SET marcado = EXCLUDED.marcado,
                    atualizado_por = EXCLUDED.atualizado_por, atualizado_em = EXCLUDED.atualizado_em""",
                chave, java.sql.Date.valueOf(semana), plataforma, marcado, usuario);
    }

    /** Marca do iFood (o padrão até a alteração ser separada por plataforma). */
    public void marcarAlteracaoCardapio(String chave, LocalDate semana, boolean marcado, String usuario) {
        marcarAlteracaoCardapio(chave, semana, marcado, usuario, "IFOOD");
    }

    public List<OperacaoBi> operacoesBi() {
        return jdbc.query("""
                SELECT DISTINCT ON (b.id_operacao) b.id_operacao, b.plataforma, b.operacao, b.loja, v.merchant_id, v.metodo
                FROM painel_bi_periodo b LEFT JOIN painel_operacao_vinculo v ON v.id_operacao = b.id_operacao
                WHERE b.id_operacao IS NOT NULL
                ORDER BY b.id_operacao, b.data_inicio DESC
                """, (rs, i) -> new OperacaoBi(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6)));
    }

    public void vincular(int idOperacao, String merchantId, String metodo, OffsetDateTime agora) {
        jdbc.update("""
                INSERT INTO painel_operacao_vinculo (id_operacao, merchant_id, metodo, atualizado_em) VALUES (?,?,?,?)
                ON CONFLICT (id_operacao) DO UPDATE SET merchant_id = EXCLUDED.merchant_id, metodo = EXCLUDED.metodo,
                    atualizado_em = EXCLUDED.atualizado_em
                """, idOperacao, merchantId, metodo, agora);
        if (merchantId != null) {
            migrarChave("bi:" + idOperacao, merchantId);
        }
    }

    /**
     * Tabelas guardadas pela chave da loja, com as outras colunas da chave primária. Quando uma operação da base
     * antiga ("bi:N") ganha vínculo com a loja do iFood, o que foi marcado ou lançado na chave antiga (alteração de
     * cardápio, ajustes, acompanhamento, conversão/repasse manual, acessos, cliente, loja inativa e vínculo
     * da 99) passa para a loja. Se a loja já tiver o mesmo registro, o dela fica e o antigo não é apagado.
     */
    static final List<String[]> TABELAS_POR_CHAVE = List.of(
            new String[]{"painel_alteracao_cardapio", "semana", "plataforma"},
            new String[]{"painel_ajuste_cardapio"},
            new String[]{"painel_acompanhamento", "semana"},
            new String[]{"painel_acompanhamento_semana", "inicio"},
            new String[]{"painel_manual", "periodo_tipo", "data_inicio"},
            new String[]{"usuario_loja", "usuario_id"},
            new String[]{"painel_cliente_loja", ""},
            new String[]{"painel_loja_inativa", ""},
            new String[]{"food99_vinculo"});

    /** Passa os registros da chave {@code de} para a chave {@code para}; devolve quantos passaram. */
    public int migrarChave(String de, String para) {
        if (de == null || para == null || de.equals(para)) {
            return 0;
        }
        int total = 0;
        for (String[] t : TABELAS_POR_CHAVE) {
            String tabela = t[0];
            String sql;
            if (t.length == 1) {
                // a chave não faz parte da chave primária: não há conflito
                sql = "UPDATE " + tabela + " SET chave = ? WHERE chave = ?";
                total += jdbc.update(sql, para, de);
                continue;
            }
            StringBuilder iguais = new StringBuilder();
            for (int i = 1; i < t.length; i++) {
                if (!t[i].isEmpty()) {
                    iguais.append(" AND x.").append(t[i]).append(" = ").append(tabela).append('.').append(t[i]);
                }
            }
            sql = "UPDATE " + tabela + " SET chave = ? WHERE chave = ? AND NOT EXISTS (SELECT 1 FROM " + tabela
                    + " x WHERE x.chave = ?" + iguais + ")";
            total += jdbc.update(sql, para, de, para);
        }
        return total;
    }

    /** Vínculos manuais não são trocados pela importação automática. */
    public boolean vinculoManual(int idOperacao) {
        Boolean b = jdbc.query("SELECT metodo = 'MANUAL' FROM painel_operacao_vinculo WHERE id_operacao = ?",
                rs -> rs.next() ? rs.getBoolean(1) : Boolean.FALSE, idOperacao);
        return Boolean.TRUE.equals(b);
    }

    public record PeriodoBi(String chave, String plataforma, String periodoTipo, LocalDate inicio, LocalDate fim,
                            Integer pedidos, BigDecimal faturamento, BigDecimal ticket, BigDecimal repasse,
                            BigDecimal conversao, Integer novosClientes, BigDecimal tempoEntrega, Integer cancelamentos,
                            BigDecimal tempoAberto, BigDecimal incentivosIfood, BigDecimal incentivosLoja,
                            BigDecimal valorBruto, BigDecimal valorLiquido, BigDecimal recebidoViaLoja,
                            BigDecimal repassadoPlataforma) {
    }

    /** Períodos do BI; chave = merchant_id quando vinculado, senão "bi:<id_operacao>". */
    public List<PeriodoBi> periodosBi(String periodoTipo, LocalDate de, LocalDate ate) {
        return jdbc.query("""
                SELECT COALESCE(v.merchant_id, 'bi:' || b.id_operacao) AS chave, b.plataforma, b.periodo_tipo,
                       b.data_inicio, b.data_fim, b.qtd_pedidos, b.valor_itens, b.ticket_medio, b.repasse, b.conversao,
                       b.novos_clientes, b.tempo_entrega, b.qtd_cancelamentos, b.tempo_aberto,
                       b.incentivos_ifood, b.incentivos_loja, b.valor_bruto, b.valor_liquido, b.recebido_via_loja,
                       b.repassado_plataforma
                FROM painel_bi_periodo b LEFT JOIN painel_operacao_vinculo v ON v.id_operacao = b.id_operacao
                WHERE b.periodo_tipo = ? AND b.data_inicio BETWEEN ? AND ?
                """, (rs, i) -> new PeriodoBi(rs.getString("chave"), rs.getString("plataforma"),
                rs.getString("periodo_tipo"), data(rs, "data_inicio"), data(rs, "data_fim"),
                (Integer) rs.getObject("qtd_pedidos"), rs.getBigDecimal("valor_itens"), rs.getBigDecimal("ticket_medio"),
                rs.getBigDecimal("repasse"), rs.getBigDecimal("conversao"), (Integer) rs.getObject("novos_clientes"),
                rs.getBigDecimal("tempo_entrega"), (Integer) rs.getObject("qtd_cancelamentos"),
                rs.getBigDecimal("tempo_aberto"), rs.getBigDecimal("incentivos_ifood"),
                rs.getBigDecimal("incentivos_loja"), rs.getBigDecimal("valor_bruto"), rs.getBigDecimal("valor_liquido"),
                rs.getBigDecimal("recebido_via_loja"), rs.getBigDecimal("repassado_plataforma")), periodoTipo, Date.valueOf(de), Date.valueOf(ate));
    }

    public OffsetDateTime biImportadoEm() {
        return jdbc.query("SELECT max(importado_em) FROM painel_bi_periodo",
                rs -> rs.next() ? rs.getObject(1, OffsetDateTime.class) : null);
    }

    // ----------------------------------------------------------------- manual

    public record Manual(String chave, String periodoTipo, LocalDate inicio, BigDecimal conversao, BigDecimal repasse,
                         OffsetDateTime atualizadoEm, String atualizadoPor, BigDecimal valorBruto,
                         BigDecimal valorLiquido, BigDecimal recebidoViaLoja, BigDecimal repassadoPlataforma) {

        public Manual(String chave, String periodoTipo, LocalDate inicio, BigDecimal conversao, BigDecimal repasse,
                      OffsetDateTime atualizadoEm, String atualizadoPor) {
            this(chave, periodoTipo, inicio, conversao, repasse, atualizadoEm, atualizadoPor, null, null, null, null);
        }
    }

    public void salvarManual(String chave, String periodoTipo, LocalDate inicio, BigDecimal conversao,
                             BigDecimal repasse, String usuario, OffsetDateTime agora) {
        salvarManual(new Manual(chave, periodoTipo, inicio, conversao, repasse, agora, usuario));
    }

    /** Grava (substitui) os valores do Portal da loja no período. */
    public void salvarManual(Manual m) {
        jdbc.update("""
                INSERT INTO painel_manual (chave, periodo_tipo, data_inicio, conversao, repasse, atualizado_em, atualizado_por,
                    valor_bruto, valor_liquido, recebido_via_loja, repassado_plataforma)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (chave, periodo_tipo, data_inicio) DO UPDATE SET conversao = EXCLUDED.conversao,
                    repasse = EXCLUDED.repasse, atualizado_em = EXCLUDED.atualizado_em, atualizado_por = EXCLUDED.atualizado_por,
                    valor_bruto = EXCLUDED.valor_bruto, valor_liquido = EXCLUDED.valor_liquido,
                    recebido_via_loja = EXCLUDED.recebido_via_loja, repassado_plataforma = EXCLUDED.repassado_plataforma
                """, m.chave(), m.periodoTipo(), Date.valueOf(m.inicio()), m.conversao(), m.repasse(), m.atualizadoEm(),
                m.atualizadoPor(), m.valorBruto(), m.valorLiquido(), m.recebidoViaLoja(), m.repassadoPlataforma());
    }

    /** Conversão, novos clientes e tempo de entrega da 99 lançados à mão (Portal 99Food). */
    public record Manual99(String chave, String periodoTipo, LocalDate inicio, BigDecimal conversao,
                           Integer novosClientes, BigDecimal tempoEntrega) {
    }

    public void salvarManual99(Manual99 m, String usuario, OffsetDateTime agora) {
        jdbc.update("""
                INSERT INTO painel_manual_99 (chave, periodo_tipo, data_inicio, conversao, novos_clientes, tempo_entrega,
                    atualizado_em, atualizado_por) VALUES (?,?,?,?,?,?,?,?)
                ON CONFLICT (chave, periodo_tipo, data_inicio) DO UPDATE SET conversao = EXCLUDED.conversao,
                    novos_clientes = EXCLUDED.novos_clientes, tempo_entrega = EXCLUDED.tempo_entrega,
                    atualizado_em = EXCLUDED.atualizado_em, atualizado_por = EXCLUDED.atualizado_por
                """, m.chave(), m.periodoTipo(), Date.valueOf(m.inicio()), m.conversao(), m.novosClientes(),
                m.tempoEntrega(), agora, usuario);
    }

    public List<Manual99> manuais99(String periodoTipo, LocalDate de, LocalDate ate) {
        return jdbc.query("SELECT * FROM painel_manual_99 WHERE periodo_tipo = ? AND data_inicio BETWEEN ? AND ?",
                (rs, i) -> new Manual99(rs.getString("chave"), rs.getString("periodo_tipo"), data(rs, "data_inicio"),
                        rs.getBigDecimal("conversao"), (Integer) rs.getObject("novos_clientes"),
                        rs.getBigDecimal("tempo_entrega")),
                periodoTipo, Date.valueOf(de), Date.valueOf(ate));
    }

    /** Apaga o lançamento manual (a base histórica passa a valer). */
    public void apagarManual(String chave, String periodoTipo, LocalDate inicio) {
        jdbc.update("DELETE FROM painel_manual WHERE chave = ? AND periodo_tipo = ? AND data_inicio = ?",
                chave, periodoTipo, Date.valueOf(inicio));
    }

    /** Chaves do painel ligadas à operação do BI: a loja vinculada e "bi:<id>". */
    public List<String> chavesDaOperacao(int idOperacao) {
        List<String> out = new ArrayList<>(jdbc.queryForList(
                "SELECT merchant_id FROM painel_operacao_vinculo WHERE id_operacao = ? AND merchant_id IS NOT NULL",
                String.class, idOperacao));
        out.add("bi:" + idOperacao);
        return out;
    }

    /** Operações do BI ligadas à chave do painel (merchant_id ou "bi:<id>"). */
    public List<Integer> operacoesDaChave(String chave) {
        if (chave.startsWith("bi:")) {
            return List.of(Integer.parseInt(chave.substring(3)));
        }
        return jdbc.queryForList("SELECT id_operacao FROM painel_operacao_vinculo WHERE merchant_id = ? ORDER BY 1",
                Integer.class, chave);
    }

    public List<Manual> manuais(String periodoTipo, LocalDate de, LocalDate ate) {
        return jdbc.query("SELECT * FROM painel_manual WHERE periodo_tipo = ? AND data_inicio BETWEEN ? AND ?",
                (rs, i) -> new Manual(rs.getString("chave"), rs.getString("periodo_tipo"), data(rs, "data_inicio"),
                        rs.getBigDecimal("conversao"), rs.getBigDecimal("repasse"),
                        rs.getObject("atualizado_em", OffsetDateTime.class), rs.getString("atualizado_por"),
                        rs.getBigDecimal("valor_bruto"), rs.getBigDecimal("valor_liquido"),
                        rs.getBigDecimal("recebido_via_loja"), rs.getBigDecimal("repassado_plataforma")),
                periodoTipo, Date.valueOf(de), Date.valueOf(ate));
    }

    // ----------------------------------------------------------------- lojas

    /** Lojas desativadas (não atendidas mais): ficam fora da carteira da equipe. */
    public java.util.Set<String> lojasInativas() {
        return new java.util.HashSet<>(jdbc.queryForList("SELECT chave FROM painel_loja_inativa", String.class));
    }

    public void marcarInativa(String chave, boolean inativa, String usuario) {
        if (inativa) {
            jdbc.update("INSERT INTO painel_loja_inativa (chave, desativada_por) VALUES (?, ?) ON CONFLICT (chave) DO NOTHING",
                    chave, usuario);
        } else {
            jdbc.update("DELETE FROM painel_loja_inativa WHERE chave = ?", chave);
        }
    }

    public Map<String, String> nomesLojas() {
        Map<String, String> out = new HashMap<>();
        jdbc.query("SELECT merchant_id, nome FROM ifood_merchant", rs -> {
            out.put(rs.getString(1), rs.getString(2));
        });
        return out;
    }

    /** Troca os cancelamentos por motivo dos dias de..ate da loja pelos lidos agora. */
    @org.springframework.transaction.annotation.Transactional
    public void salvarCancelamentos(String merchantId, LocalDate de, LocalDate ate, List<LeitorKpis.Cancelamento> cs) {
        jdbc.update("DELETE FROM painel_cancelamento WHERE merchant_id = ? AND dia BETWEEN ? AND ?", merchantId,
                Date.valueOf(de), Date.valueOf(ate));
        jdbc.batchUpdate("INSERT INTO painel_cancelamento (merchant_id, dia, origem, codigo, motivo, quantidade) VALUES (?,?,?,?,?,?)",
                cs.stream().map(c -> new Object[]{merchantId, Date.valueOf(c.dia()), c.origem(), c.codigo(), c.motivo(), c.quantidade()})
                        .toList());
    }

    public record CancelamentoAgrupado(String merchantId, String origem, String codigo, String motivo, int quantidade) {
    }

    /** Cancelamentos por loja, origem e motivo no período (merchantId nulo = todas). */
    public List<CancelamentoAgrupado> cancelamentos(String merchantId, LocalDate de, LocalDate ate) {
        String filtro = merchantId == null ? "" : " AND merchant_id = ?";
        List<Object> args = new java.util.ArrayList<>(List.of(Date.valueOf(de), Date.valueOf(ate)));
        if (merchantId != null) {
            args.add(merchantId);
        }
        return jdbc.query("SELECT merchant_id, origem, codigo, motivo, sum(quantidade) FROM painel_cancelamento"
                        + " WHERE dia BETWEEN ? AND ?" + filtro + " GROUP BY 1, 2, 3, 4",
                (rs, i) -> new CancelamentoAgrupado(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getInt(5)), args.toArray());
    }

    /** Lojas que já têm cancelamentos por motivo guardados desde o dia dado. */
    public java.util.Set<String> comCancelamentosDesde(LocalDate de) {
        return new java.util.HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT merchant_id FROM painel_cancelamento WHERE dia <= ?", String.class, Date.valueOf(de)));
    }

    public List<String> lojasAtivas() {
        return new ArrayList<>(jdbc.queryForList("SELECT merchant_id FROM ifood_merchant WHERE ativo ORDER BY nome",
                String.class));
    }

    private static LocalDate data(ResultSet rs, String col) throws SQLException {
        Date d = rs.getDate(col);
        return d == null ? null : d.toLocalDate();
    }
}
