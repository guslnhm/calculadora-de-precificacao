package com.precificacao.precificacao.ifood.financeiro;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class FinanceiroIfoodRepository {

    private final JdbcTemplate jdbc;

    public FinanceiroIfoodRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Date d(LocalDate x) {
        return x == null ? null : Date.valueOf(x);
    }

    @Transactional
    public void salvarVendas(String merchantId, List<LeitorFinanceiro.Venda> vendas) {
        for (LeitorFinanceiro.Venda v : vendas) {
            SuperVenda.Classificacao sv = v.superVenda() == null ? SuperVenda.Classificacao.NADA : v.superVenda();
            jdbc.update("""
                    INSERT INTO ifood_fin_venda (merchant_id, sale_id, short_id, criado_em, dia, status, canal, tipo_entrega,
                        itens, taxa_entrega, taxa_servico, beneficio_ifood, beneficio_loja, beneficio_outros, comissao,
                        taxa_pagamento, outros, saldo, pagamento, responsavel, repasse_previsto, json, atualizado_em,
                        super_cancelamento, super_chamado, super_codigo, super_entregue, super_valor, super_versao, pronto)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, now(), ?,?,?,?,?,?,?)
                    ON CONFLICT (merchant_id, sale_id) DO UPDATE SET short_id = EXCLUDED.short_id, criado_em = EXCLUDED.criado_em,
                        dia = EXCLUDED.dia, status = EXCLUDED.status, canal = EXCLUDED.canal, tipo_entrega = EXCLUDED.tipo_entrega,
                        itens = EXCLUDED.itens, taxa_entrega = EXCLUDED.taxa_entrega, taxa_servico = EXCLUDED.taxa_servico,
                        beneficio_ifood = EXCLUDED.beneficio_ifood, beneficio_loja = EXCLUDED.beneficio_loja,
                        beneficio_outros = EXCLUDED.beneficio_outros, comissao = EXCLUDED.comissao,
                        taxa_pagamento = EXCLUDED.taxa_pagamento, outros = EXCLUDED.outros, saldo = EXCLUDED.saldo,
                        pagamento = EXCLUDED.pagamento, responsavel = EXCLUDED.responsavel,
                        repasse_previsto = EXCLUDED.repasse_previsto, json = EXCLUDED.json, atualizado_em = now(),
                        super_cancelamento = EXCLUDED.super_cancelamento, super_chamado = EXCLUDED.super_chamado,
                        super_codigo = EXCLUDED.super_codigo, super_entregue = EXCLUDED.super_entregue,
                        super_valor = EXCLUDED.super_valor, super_versao = EXCLUDED.super_versao, pronto = EXCLUDED.pronto
                    WHERE (ifood_fin_venda.status, ifood_fin_venda.itens, ifood_fin_venda.saldo, ifood_fin_venda.repasse_previsto,
                           ifood_fin_venda.super_cancelamento, ifood_fin_venda.super_chamado, ifood_fin_venda.super_versao,
                           ifood_fin_venda.pronto)
                      IS DISTINCT FROM (EXCLUDED.status, EXCLUDED.itens, EXCLUDED.saldo, EXCLUDED.repasse_previsto,
                           EXCLUDED.super_cancelamento, EXCLUDED.super_chamado, EXCLUDED.super_versao, EXCLUDED.pronto)
                      -- o iFood às vezes devolve uma venda já faturada vazia (bag 0, sem lançamentos): não apaga o que
                      -- já tínhamos; a venda só é trocada por uma sem valores se o status mudou
                      AND NOT (EXCLUDED.itens IS NULL AND ifood_fin_venda.itens IS NOT NULL
                               AND EXCLUDED.status IS NOT DISTINCT FROM ifood_fin_venda.status)""",
                    merchantId, v.saleId(), v.shortId(), v.criadoEm(), d(v.dia()), v.status(), v.canal(), v.tipoEntrega(),
                    v.itens(), v.taxaEntrega(), v.taxaServico(), v.beneficioIfood(), v.beneficioLoja(),
                    v.beneficioOutros(), v.comissao(), v.taxaPagamento(), v.outros(), v.saldo(), v.pagamento(),
                    v.responsavel(), d(v.repassePrevisto()), v.json(), sv.cancelamento(), sv.chamado(), sv.codigo(),
                    sv.entregue(), sv.valor(), SuperVenda.VERSAO, pronto(v.json()));
        }
    }

    /** JSON da venda como a API Sales devolveu (para conferir campos). */
    public java.util.Optional<String> jsonVenda(String merchantId, String saleId) {
        return jdbc.queryForList("SELECT json FROM ifood_fin_venda WHERE merchant_id = ? AND sale_id = ?", String.class,
                merchantId, saleId).stream().findFirst();
    }

    /** Dias (de .. ate) com venda ainda sem valores (a API Sales não tinha os valores quando foi buscada). */
    public List<LocalDate> diasIncompletos(String merchantId, LocalDate de, LocalDate ate) {
        return jdbc.queryForList("SELECT DISTINCT dia FROM ifood_fin_venda WHERE merchant_id = ? AND dia BETWEEN ? AND ?"
                + " AND status <> 'CANCELLED' AND (itens IS NULL OR saldo IS NULL) ORDER BY dia", Date.class, merchantId, Date.valueOf(de), Date.valueOf(ate))
                .stream().map(Date::toLocalDate).toList();
    }

    /** Dias de detalhe guardados lançamento a lançamento; antes disso, só as somas por dia. */
    public static final int DIAS_DETALHE = 45;

    /** Dia do lançamento: o do pedido (no fuso das lojas); sem pedido, o início da apuração. */
    public static final String DIA_SQL = "coalesce((ref_data AT TIME ZONE 'America/Sao_Paulo')::date, periodo_inicio)";

    /** Estado com o 1º dia somado pela chave nova (identidade do lançamento); antes dele, as somas já estão feitas. */
    public static final String CHAVE_V2 = "chave_v2_desde";
    private volatile LocalDate chaveV2Desde;

    private LocalDate chaveV2Desde() {
        if (chaveV2Desde == null) {
            String v = estado(CHAVE_V2);
            if (v != null) {
                chaveV2Desde = LocalDate.parse(v);
            }
        }
        return chaveV2Desde;
    }

    /**
     * Guarda os lançamentos: cada um é somado uma única vez em ifood_fin_evento_dia (marcado em
     * ifood_fin_evento_visto) e, se for dos últimos 45 dias, guardado também com o detalhe.
     */
    @Transactional
    public void salvarEventos(String merchantId, List<LeitorFinanceiro.Evento> eventos) {
        LocalDate corte = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")).minusDays(DIAS_DETALHE);
        LocalDate limite = chaveV2Desde();
        for (LeitorFinanceiro.Evento e : eventos) {
            LocalDate dia = e.refData() != null
                    ? e.refData().atZoneSameInstant(java.time.ZoneId.of("America/Sao_Paulo")).toLocalDate()
                    : e.periodoInicio();
            if (dia == null) {
                continue;
            }
            if (limite != null && dia.isBefore(limite)) {
                // somas antigas (chave antiga) ou refeitura ainda não feita: não soma de novo pela chave nova
                continue;
            }
            LocalDate pIni = e.periodoInicio() == null ? SEM_PERIODO : e.periodoInicio();
            LocalDate pFim = e.periodoFim() == null ? pIni : e.periodoFim();
            jdbc.update("""
                    WITH novo AS (
                      INSERT INTO ifood_fin_evento_visto (hash) VALUES (hashtextextended(? || ':' || ?, 0))
                      ON CONFLICT DO NOTHING RETURNING hash)
                    INSERT INTO ifood_fin_evento_dia (merchant_id, dia, nome, descricao, impacto, periodo_inicio, periodo_fim,
                        valor, qtd)
                    SELECT ?, ?, ?, ?, ?, ?, ?, ?, 1 FROM novo
                    ON CONFLICT (merchant_id, dia, nome, descricao, impacto, periodo_inicio, periodo_fim)
                    DO UPDATE SET valor = ifood_fin_evento_dia.valor + EXCLUDED.valor, qtd = ifood_fin_evento_dia.qtd + 1""",
                    merchantId, e.chave(), merchantId, d(dia), nz(e.nome()), nz(e.descricao()), e.impacto(), d(pIni),
                    d(pFim), e.valor() == null ? BigDecimal.ZERO : e.valor());
            if (!dia.isBefore(corte)) {
                jdbc.update("""
                        INSERT INTO ifood_fin_evento (merchant_id, chave, nome, descricao, gatilho, competencia, periodo_inicio,
                            periodo_fim, ref_tipo, ref_id, ref_data, impacto, valor, base_calculo, repasse_previsto, pagamento,
                            responsavel, atualizado_em)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, now())
                        ON CONFLICT (merchant_id, chave) DO NOTHING""",
                        merchantId, e.chave(), e.nome(), e.descricao(), e.gatilho(), e.competencia(), d(e.periodoInicio()),
                        d(e.periodoFim()), e.refTipo(), e.refId(), e.refData(), e.impacto(), e.valor(), e.baseCalculo(),
                        d(e.repassePrevisto()), e.pagamento(), e.responsavel());
            }
        }
    }

    static final LocalDate SEM_PERIODO = LocalDate.of(1900, 1, 1);

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    // ------------------------------------------------------------- compactação

    /**
     * Refeitura da chave dos lançamentos: apaga, das lojas dadas, o detalhe e as somas a partir do 1º dia com detalhe
     * e marca esse dia; a coleta seguinte refaz tudo pela chave nova (os "vistos" antigos não coincidem com as chaves
     * novas). Devolve o dia.
     */
    @Transactional
    public LocalDate prepararChaveV2(LocalDate padrao, java.util.Collection<String> lojas) {
        LocalDate[] faixa = faixaDetalhe();
        LocalDate d0 = faixa == null ? padrao : faixa[0];
        String arr = FinanceiroPeriodos.arranjo(lojas);
        jdbc.update("DELETE FROM ifood_fin_evento_dia WHERE dia >= ? AND merchant_id = ANY (?::varchar[])", d(d0), arr);
        jdbc.update("DELETE FROM ifood_fin_evento WHERE merchant_id = ANY (?::varchar[])", arr);
        gravarEstado(CHAVE_V2, d0.toString());
        chaveV2Desde = d0;
        return d0;
    }

    public String estado(String chave) {
        return jdbc.query("SELECT valor FROM ifood_fin_estado WHERE chave = ?", rs -> rs.next() ? rs.getString(1) : null, chave);
    }

    public void gravarEstado(String chave, String valor) {
        jdbc.update("INSERT INTO ifood_fin_estado (chave, valor) VALUES (?, ?) ON CONFLICT (chave) DO UPDATE SET valor = EXCLUDED.valor",
                chave, valor);
    }

    /** Primeiro e último dia dos lançamentos com detalhe (nulo sem nenhum). */
    public LocalDate[] faixaDetalhe() {
        return jdbc.query("SELECT min(" + DIA_SQL + "), max(" + DIA_SQL + ") FROM ifood_fin_evento", rs -> {
            rs.next();
            java.sql.Date a = rs.getDate(1), b = rs.getDate(2);
            return a == null ? null : new LocalDate[]{a.toLocalDate(), b.toLocalDate()};
        });
    }

    /** Soma nos totais por dia os lançamentos com detalhe do trecho que ainda não foram contados. Devolve quantos. */
    @Transactional
    public int somarDetalhe(LocalDate de, LocalDate ate) {
        return jdbc.update("""
                WITH base AS (
                  SELECT hashtextextended(merchant_id || ':' || chave, 0) h, merchant_id, %1$s dia,
                         coalesce(nome, '') nome, coalesce(descricao, '') descricao, coalesce(impacto, false) impacto,
                         coalesce(periodo_inicio, DATE '1900-01-01') pi,
                         coalesce(periodo_fim, periodo_inicio, DATE '1900-01-01') pf, coalesce(valor, 0) valor
                  FROM ifood_fin_evento WHERE %1$s BETWEEN ? AND ?),
                novos AS (
                  INSERT INTO ifood_fin_evento_visto (hash) SELECT DISTINCT h FROM base ON CONFLICT DO NOTHING RETURNING hash)
                INSERT INTO ifood_fin_evento_dia (merchant_id, dia, nome, descricao, impacto, periodo_inicio, periodo_fim,
                    valor, qtd)
                SELECT merchant_id, dia, nome, descricao, impacto, pi, pf, sum(valor), count(*)
                FROM base WHERE h IN (SELECT hash FROM novos)
                GROUP BY merchant_id, dia, nome, descricao, impacto, pi, pf
                ON CONFLICT (merchant_id, dia, nome, descricao, impacto, periodo_inicio, periodo_fim)
                DO UPDATE SET valor = ifood_fin_evento_dia.valor + EXCLUDED.valor, qtd = ifood_fin_evento_dia.qtd + EXCLUDED.qtd"""
                .formatted(DIA_SQL), d(de), d(ate));
    }

    /**
     * Mantém o detalhe só dos últimos 45 dias. Na primeira vez (tabela enorme) copia os recentes, esvazia a tabela
     * com TRUNCATE (devolve o disco na hora, sem VACUUM FULL) e devolve os recentes; depois, só apaga os antigos.
     */
    @Transactional
    public void podarDetalhe(LocalDate corte, boolean esvaziar) {
        if (esvaziar) {
            jdbc.execute("CREATE TEMP TABLE fin_evento_recente ON COMMIT DROP AS SELECT * FROM ifood_fin_evento WHERE "
                    + DIA_SQL + " >= DATE '" + corte + "'");
            jdbc.execute("TRUNCATE ifood_fin_evento");
            jdbc.execute("INSERT INTO ifood_fin_evento SELECT * FROM fin_evento_recente");
        } else {
            jdbc.update("DELETE FROM ifood_fin_evento WHERE " + DIA_SQL + " < ?", d(corte));
        }
    }

    @Transactional
    public void salvarRepasses(String merchantId, List<LeitorFinanceiro.Repasse> repasses) {
        for (LeitorFinanceiro.Repasse r : repasses) {
            jdbc.update("""
                    INSERT INTO ifood_fin_repasse (merchant_id, item_id, apuracao_inicio, apuracao_fim, tipo, valor, status,
                        data_pagamento, transacao, banco, origens, atualizado_em)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?, now())
                    ON CONFLICT (merchant_id, item_id, apuracao_inicio) DO UPDATE SET apuracao_fim = EXCLUDED.apuracao_fim,
                        tipo = EXCLUDED.tipo, valor = EXCLUDED.valor, status = EXCLUDED.status,
                        data_pagamento = EXCLUDED.data_pagamento, transacao = EXCLUDED.transacao, banco = EXCLUDED.banco,
                        origens = EXCLUDED.origens, atualizado_em = now()""",
                    merchantId, r.itemId(), d(r.apuracaoInicio() == null ? LocalDate.of(1970, 1, 1) : r.apuracaoInicio()),
                    d(r.apuracaoFim()), r.tipo(), r.valor(), r.status(), d(r.dataPagamento()), r.transacao(), r.banco(),
                    r.origens());
        }
    }

    @Transactional
    public void salvarAntecipacoes(String merchantId, List<LeitorFinanceiro.Antecipacao> lista) {
        for (LeitorFinanceiro.Antecipacao a : lista) {
            jdbc.update("""
                    INSERT INTO ifood_fin_antecipacao (merchant_id, chave, apuracao_inicio, apuracao_fim, tipo, status,
                        valor_original, valor_antecipado, taxa_valor, taxa_percentual, data_original, data_antecipada, json,
                        atualizado_em)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?, now())
                    ON CONFLICT (merchant_id, chave) DO UPDATE SET status = EXCLUDED.status, atualizado_em = now()""",
                    merchantId, a.chave(), d(a.apuracaoInicio()), d(a.apuracaoFim()), a.tipo(), a.status(),
                    a.valorOriginal(), a.valorAntecipado(), a.taxaValor(), a.taxaPercentual(), d(a.dataOriginal()),
                    d(a.dataAntecipada()), a.json());
        }
    }

    public void coletaOk(String merchantId, String nome, LocalDate de, LocalDate ate, OffsetDateTime quando) {
        jdbc.update("""
                INSERT INTO ifood_fin_coleta (merchant_id, nome, ultima_coleta, de, ate, erro) VALUES (?,?,?,?,?,NULL)
                ON CONFLICT (merchant_id) DO UPDATE SET nome = EXCLUDED.nome, ultima_coleta = EXCLUDED.ultima_coleta,
                    de = EXCLUDED.de, ate = EXCLUDED.ate, erro = NULL""", merchantId, nome, quando, d(de), d(ate));
    }

    public void coletaErro(String merchantId, String nome, String erro) {
        jdbc.update("""
                INSERT INTO ifood_fin_coleta (merchant_id, nome, erro) VALUES (?,?,?)
                ON CONFLICT (merchant_id) DO UPDATE SET nome = EXCLUDED.nome, erro = EXCLUDED.erro""",
                merchantId, nome, erro);
    }

    public List<Map<String, Object>> lojas() {
        return jdbc.queryForList("SELECT merchant_id, nome, ultima_coleta, de, ate, erro FROM ifood_fin_coleta ORDER BY nome");
    }

    // ----------------------------------------------------------------- leitura

    public List<Map<String, Object>> vendas(String merchantId, LocalDate de, LocalDate ate) {
        return jdbc.queryForList("""
                SELECT sale_id, short_id, criado_em, dia, status, canal, tipo_entrega, itens, taxa_entrega, taxa_servico,
                       beneficio_ifood, beneficio_loja, beneficio_outros, comissao, taxa_pagamento, outros, saldo,
                       pagamento, responsavel, repasse_previsto
                FROM ifood_fin_venda WHERE merchant_id = ? AND dia BETWEEN ? AND ? ORDER BY criado_em""",
                merchantId, d(de), d(ate));
    }

    public List<Map<String, Object>> eventos(String merchantId, LocalDate de, LocalDate ate) {
        return jdbc.queryForList("""
                SELECT nome, descricao, gatilho, competencia, periodo_inicio, periodo_fim, ref_tipo, ref_id, ref_data,
                       impacto, valor, base_calculo, repasse_previsto, pagamento, responsavel
                FROM ifood_fin_evento WHERE merchant_id = ? AND periodo_inicio BETWEEN ? AND ?
                ORDER BY periodo_inicio, ref_data NULLS FIRST, nome""", merchantId, d(de), d(ate));
    }

    public List<Map<String, Object>> repasses(String merchantId, LocalDate de, LocalDate ate) {
        return jdbc.queryForList("""
                SELECT item_id, apuracao_inicio, apuracao_fim, tipo, valor, status, data_pagamento, transacao, banco, origens
                FROM ifood_fin_repasse WHERE merchant_id = ?
                  AND (data_pagamento BETWEEN ? AND ? OR apuracao_inicio BETWEEN ? AND ?)
                ORDER BY apuracao_inicio, tipo""", merchantId, d(de), d(ate), d(de), d(ate));
    }

    public List<Map<String, Object>> antecipacoes(String merchantId, LocalDate de, LocalDate ate) {
        return jdbc.queryForList("""
                SELECT apuracao_inicio, apuracao_fim, tipo, status, valor_original, valor_antecipado, taxa_valor,
                       taxa_percentual, data_original, data_antecipada
                FROM ifood_fin_antecipacao WHERE merchant_id = ? AND apuracao_inicio BETWEEN ? AND ?
                ORDER BY apuracao_inicio""", merchantId, d(de), d(ate));
    }

    /** Soma dos eventos com impacto no repasse dentro de um período de apuração. */
    public BigDecimal somaEventosComImpacto(String merchantId, LocalDate ini, LocalDate fim) {
        return jdbc.queryForObject("""
                SELECT COALESCE(sum(valor), 0) FROM %s
                WHERE merchant_id = ? AND impacto AND periodo_inicio >= ? AND periodo_fim <= ?""".formatted(
                "S".equals(estado("compactado")) ? "ifood_fin_evento_dia"
                        : "(SELECT merchant_id, impacto, valor, periodo_inicio, coalesce(periodo_fim, periodo_inicio) periodo_fim"
                        + " FROM ifood_fin_evento) ev"),
                BigDecimal.class, merchantId, d(ini), d(fim));
    }

    // ------------------------------------------------------------- conciliação

    public record Conciliacao(String merchantId, String competencia, String requestId, String status,
                              OffsetDateTime pedidoEm, OffsetDateTime prontoEm, String erro, Integer linhas,
                              BigDecimal totalImpacto) {
    }

    public Optional<Conciliacao> conciliacao(String merchantId, String competencia) {
        return jdbc.query("""
                SELECT merchant_id, competencia, request_id, status, pedido_em, pronto_em, erro, linhas, total_impacto
                FROM ifood_fin_conciliacao WHERE merchant_id = ? AND competencia = ?""",
                (rs, i) -> new Conciliacao(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, OffsetDateTime.class), rs.getObject(6, OffsetDateTime.class), rs.getString(7),
                        (Integer) rs.getObject(8), rs.getBigDecimal(9)), merchantId, competencia).stream().findFirst();
    }

    public List<Conciliacao> conciliacoes(String merchantId) {
        return jdbc.query("""
                SELECT merchant_id, competencia, request_id, status, pedido_em, pronto_em, erro, linhas, total_impacto
                FROM ifood_fin_conciliacao WHERE merchant_id = ? ORDER BY competencia DESC""",
                (rs, i) -> new Conciliacao(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, OffsetDateTime.class), rs.getObject(6, OffsetDateTime.class), rs.getString(7),
                        (Integer) rs.getObject(8), rs.getBigDecimal(9)), merchantId);
    }

    public void conciliacaoPedida(String merchantId, String competencia, String requestId) {
        jdbc.update("""
                INSERT INTO ifood_fin_conciliacao (merchant_id, competencia, request_id, status, pedido_em)
                VALUES (?,?,?, 'PROCESSANDO', now())
                ON CONFLICT (merchant_id, competencia) DO UPDATE SET request_id = EXCLUDED.request_id,
                    status = 'PROCESSANDO', pedido_em = now(), pronto_em = NULL, erro = NULL""",
                merchantId, competencia, requestId);
    }

    public void conciliacaoPronta(String merchantId, String competencia, byte[] gz, int linhas, BigDecimal total) {
        jdbc.update("""
                UPDATE ifood_fin_conciliacao SET status = 'PRONTO', pronto_em = now(), erro = NULL, arquivo_gz = ?,
                    linhas = ?, total_impacto = ? WHERE merchant_id = ? AND competencia = ?""",
                gz, linhas, total, merchantId, competencia);
    }

    public void conciliacaoErro(String merchantId, String competencia, String erro) {
        jdbc.update("UPDATE ifood_fin_conciliacao SET status = 'ERRO', erro = ? WHERE merchant_id = ? AND competencia = ?",
                erro, merchantId, competencia);
    }

    public Optional<byte[]> arquivoConciliacao(String merchantId, String competencia) {
        return jdbc.query("SELECT arquivo_gz FROM ifood_fin_conciliacao WHERE merchant_id = ? AND competencia = ? "
                        + "AND arquivo_gz IS NOT NULL", (rs, i) -> rs.getBytes(1), merchantId, competencia)
                .stream().findFirst();
    }

    /** Uma venda do dia (API Sales), com o que o cálculo do custo do iFood precisa. */
    public record VendaDia(String merchantId, String status, String tipoEntrega, String pagamento, String responsavel,
                           BigDecimal itens, BigDecimal taxaEntrega, BigDecimal taxaServico, BigDecimal beneficioIfood,
                           BigDecimal beneficioLoja, BigDecimal beneficioOutros, BigDecimal saldo) {
    }

    public List<VendaDia> vendasDoDia(LocalDate dia) {
        return jdbc.query("""
                SELECT merchant_id, status, tipo_entrega, pagamento, responsavel, itens, taxa_entrega, taxa_servico,
                       beneficio_ifood, beneficio_loja, beneficio_outros, saldo
                FROM ifood_fin_venda WHERE dia = ?""",
                (rs, i) -> new VendaDia(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12)),
                Date.valueOf(dia));
    }

    /** Vendas concluídas do dia já coletadas da API Sales (todas as lojas). */
    public int vendasConcluidas(LocalDate dia) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ifood_fin_venda WHERE dia = ? AND status = 'CONCLUDED'"
                        + " AND itens IS NOT NULL",
                Integer.class, Date.valueOf(dia));
        return n == null ? 0 : n;
    }

    /**
     * Fechamento de um dia de uma loja pelas vendas da API Sales (mesmas regras dos destaques): bruto = itens, mais a
     * taxa de entrega quando a entrega não é do iFood; repasse = saldo, mais o que o cliente pagou direto à loja;
     * cancelada com saldo positivo entra só no repasse.
     */
    public record FechamentoDia(String merchantId, LocalDate dia, int pedidos, int comValor, BigDecimal bruto,
                                BigDecimal descontoLoja, BigDecimal comissao, BigDecimal taxaPagamento,
                                BigDecimal repasse) {
    }

    public List<FechamentoDia> fechamentos(LocalDate de, LocalDate ate, java.util.Collection<String> merchants) {
        String filtro = merchants == null ? "" : " AND merchant_id IN ("
                + String.join(",", java.util.Collections.nCopies(Math.max(1, merchants.size()), "?")) + ")";
        List<Object> args = new java.util.ArrayList<>(List.of(Date.valueOf(de), Date.valueOf(ate)));
        if (merchants != null) {
            args.addAll(merchants.isEmpty() ? List.of("-") : merchants);
        }
        return jdbc.query("""
                SELECT merchant_id, dia,
                  count(*) FILTER (WHERE status <> 'CANCELLED') pedidos,
                  count(*) FILTER (WHERE status <> 'CANCELLED' AND saldo IS NOT NULL AND itens IS NOT NULL) com_valor,
                  COALESCE(sum(itens + CASE WHEN tipo_entrega LIKE 'FULL_SERVICE%' THEN 0 ELSE COALESCE(taxa_entrega, 0) END)
                    FILTER (WHERE status <> 'CANCELLED' AND saldo IS NOT NULL AND itens IS NOT NULL), 0) bruto,
                  COALESCE(sum(beneficio_loja) FILTER (WHERE status <> 'CANCELLED' AND saldo IS NOT NULL), 0) desconto,
                  COALESCE(sum(comissao) FILTER (WHERE status <> 'CANCELLED' AND saldo IS NOT NULL), 0) comissao,
                  COALESCE(sum(taxa_pagamento) FILTER (WHERE status <> 'CANCELLED' AND saldo IS NOT NULL), 0) taxa_pag,
                  COALESCE(sum(CASE
                    WHEN status = 'CANCELLED' THEN GREATEST(COALESCE(saldo, 0), 0)
                    WHEN saldo IS NULL OR itens IS NULL THEN 0
                    ELSE saldo + CASE WHEN COALESCE(responsavel, '') LIKE '%MERCHANT%' AND COALESCE(responsavel, '') NOT LIKE '%IFOOD%'
                      THEN GREATEST(itens + COALESCE(taxa_entrega, 0) + abs(COALESCE(taxa_servico, 0))
                        - COALESCE(beneficio_ifood, 0) - COALESCE(beneficio_loja, 0) - COALESCE(beneficio_outros, 0), 0)
                      ELSE 0 END
                  END), 0) repasse
                FROM ifood_fin_venda WHERE dia BETWEEN ? AND ?""" + filtro + " GROUP BY merchant_id, dia",
                (rs, i) -> new FechamentoDia(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getInt(3), rs.getInt(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9)),
                args.toArray());
    }

    /**
     * Uma venda do dia com a conta do custo aberta (aba Ontem). recebido = o que o cliente pagou direto à loja (loja
     * responsável pelo pagamento); repasse = saldo + recebido (cancelada: só o saldo positivo).
     */
    public record VendaDetalhe(String loja, String pedido, java.time.OffsetDateTime hora, String status, boolean entregaIfood,
                               String pagamento, String responsavel, BigDecimal itens, BigDecimal taxaEntrega,
                               BigDecimal taxaServico, BigDecimal descontoIfood, BigDecimal descontoLoja,
                               BigDecimal descontoOutros, BigDecimal comissao, BigDecimal taxaPagamento, BigDecimal saldo,
                               BigDecimal recebido, BigDecimal repasse, BigDecimal comissaoPct, BigDecimal comissaoBase,
                               BigDecimal taxaPagamentoPct, BigDecimal taxaPagamentoBase) {
    }

    public List<VendaDetalhe> vendasDetalhe(java.util.Collection<String> merchants, LocalDate dia) {
        if (merchants.isEmpty()) {
            return List.of();
        }
        List<Object> args = new java.util.ArrayList<>(List.of(Date.valueOf(dia)));
        args.addAll(merchants);
        return jdbc.query("""
                SELECT merchant_id, short_id, criado_em, status, COALESCE(tipo_entrega, '') LIKE 'FULL_SERVICE%' ent_ifood,
                       pagamento, responsavel, itens, taxa_entrega, taxa_servico, beneficio_ifood, beneficio_loja,
                       beneficio_outros, comissao, taxa_pagamento, saldo,
                       CASE WHEN status <> 'CANCELLED' AND itens IS NOT NULL AND COALESCE(responsavel, '') LIKE '%MERCHANT%'
                                 AND COALESCE(responsavel, '') NOT LIKE '%IFOOD%'
                            THEN GREATEST(itens + COALESCE(taxa_entrega, 0) + abs(COALESCE(taxa_servico, 0))
                              - COALESCE(beneficio_ifood, 0) - COALESCE(beneficio_loja, 0) - COALESCE(beneficio_outros, 0), 0)
                            ELSE 0 END recebido,
                       f.com_pct, f.com_base, f.pag_pct, f.pag_base
                FROM ifood_fin_venda
                -- percentual e base da comissão e da taxa de pagamento, como o iFood lançou no pedido
                LEFT JOIN LATERAL (
                  SELECT max((en->>'feePercentage')::numeric) FILTER (WHERE en->>'financialEntryName' = 'ORDER_COMMISSION') com_pct,
                         max((en->>'feeBaseValue')::numeric) FILTER (WHERE en->>'financialEntryName' = 'ORDER_COMMISSION') com_base,
                         max((en->>'feePercentage')::numeric) FILTER (WHERE en->>'financialEntryName' = 'PAYMENT_TRANSACTION_FEE') pag_pct,
                         max((en->>'feeBaseValue')::numeric) FILTER (WHERE en->>'financialEntryName' = 'PAYMENT_TRANSACTION_FEE') pag_base
                  FROM jsonb_array_elements(CASE WHEN jsonb_typeof(json::jsonb -> 'orderEvents') = 'array'
                                                 THEN json::jsonb -> 'orderEvents' ELSE '[]'::jsonb END) ev,
                       jsonb_array_elements(CASE WHEN jsonb_typeof(ev -> 'metadata' -> 'entries') = 'array'
                                                 THEN ev -> 'metadata' -> 'entries' ELSE '[]'::jsonb END) en
                  WHERE en->>'triggerEventName' = 'ORDER_CONCLUDED'
                    AND COALESCE(en->>'feePercentage', '') ~ '^[0-9.]+$' AND COALESCE(en->>'feeBaseValue', '') ~ '^[0-9.]+$'
                ) f ON true
                WHERE dia = ? AND merchant_id IN ("""
                // concatenado (não .formatted): o SQL tem LIKE '%...%'
                + String.join(",", java.util.Collections.nCopies(merchants.size(), "?")) + ") ORDER BY criado_em", (rs, i) -> {
                    String status = rs.getString("status");
                    BigDecimal saldo = rs.getBigDecimal("saldo");
                    BigDecimal rec = rs.getBigDecimal("recebido");
                    BigDecimal repasse = saldo == null ? null : "CANCELLED".equals(status) ? saldo.max(BigDecimal.ZERO)
                            : rs.getBigDecimal("itens") == null ? null : saldo.add(rec);
                    return new VendaDetalhe(rs.getString(1), rs.getString(2), rs.getObject(3, java.time.OffsetDateTime.class),
                            status, rs.getBoolean(5), rs.getString(6), rs.getString(7), rs.getBigDecimal(8),
                            rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12),
                            rs.getBigDecimal(13), rs.getBigDecimal(14), rs.getBigDecimal(15), saldo, rec, repasse,
                            rs.getBigDecimal("com_pct"), rs.getBigDecimal("com_base"), rs.getBigDecimal("pag_pct"),
                            rs.getBigDecimal("pag_base"));
                }, args.toArray());
    }

    /** Vendas concluídas por hora (no fuso dado) das lojas no dia. */
    public Map<Integer, Integer> pedidosPorHora(java.util.Collection<String> merchants, LocalDate dia, String zona) {
        Map<Integer, Integer> out = new java.util.TreeMap<>();
        if (merchants.isEmpty()) {
            return out;
        }
        List<Object> args = new java.util.ArrayList<>(List.of(zona, Date.valueOf(dia)));
        args.addAll(merchants);
        jdbc.query("SELECT extract(hour FROM criado_em AT TIME ZONE ?)::int h, count(*) FROM ifood_fin_venda"
                + " WHERE dia = ? AND status = 'CONCLUDED' AND merchant_id IN ("
                + String.join(",", java.util.Collections.nCopies(merchants.size(), "?")) + ") GROUP BY 1",
                rs -> {
                    out.put(rs.getInt(1), rs.getInt(2));
                }, args.toArray());
        return out;
    }

    /** A loja marcou o pedido como pronto (evento READY_TO_DELIVER)? null = sem o json da venda. */
    static Boolean pronto(String json) {
        return json == null ? null : json.contains("\"READY_TO_DELIVER\"");
    }

    /** Preenche "pronto" das vendas antigas a partir do json guardado; devolve quantas atualizou (0 = acabou). */
    public int preencherProntos(int limite) {
        return jdbc.update("""
                UPDATE ifood_fin_venda SET pronto = position('"READY_TO_DELIVER"' IN json) > 0
                WHERE ctid IN (SELECT ctid FROM ifood_fin_venda WHERE pronto IS NULL AND json IS NOT NULL LIMIT ?)""",
                limite);
    }

    // ------------------------------------------------------------------ Super (cancelamentos e chamados da API Sales)

    public record VendaParaClassificar(String merchantId, String saleId, String json) {
    }

    /** Vendas desde a data ainda não classificadas pela versão atual da regra do Super. */
    public List<VendaParaClassificar> vendasParaClassificar(LocalDate desde, int limite) {
        return jdbc.query("""
                SELECT merchant_id, sale_id, json FROM ifood_fin_venda
                WHERE dia >= ? AND (super_versao IS NULL OR super_versao < ?) LIMIT ?""",
                (rs, i) -> new VendaParaClassificar(rs.getString(1), rs.getString(2), rs.getString(3)),
                Date.valueOf(desde), SuperVenda.VERSAO, limite);
    }

    public void gravarClassificacoes(List<VendaParaClassificar> vendas, List<SuperVenda.Classificacao> cs) {
        List<Object[]> args = new java.util.ArrayList<>();
        for (int i = 0; i < vendas.size(); i++) {
            SuperVenda.Classificacao c = cs.get(i);
            args.add(new Object[]{c.cancelamento(), c.chamado(), c.codigo(), c.entregue(), c.valor(), SuperVenda.VERSAO,
                    vendas.get(i).merchantId(), vendas.get(i).saleId()});
        }
        jdbc.batchUpdate("""
                UPDATE ifood_fin_venda SET super_cancelamento = ?, super_chamado = ?, super_codigo = ?, super_entregue = ?,
                    super_valor = ?, super_versao = ? WHERE merchant_id = ? AND sale_id = ?""", args);
    }

    /** Por loja na janela: [todos os pedidos, cancelamentos do Super, chamados (teto), vendas ainda sem classificar]. */
    public Map<String, int[]> contagemSuper(java.util.Collection<String> merchants, LocalDate de, LocalDate ate) {
        Map<String, int[]> out = new java.util.HashMap<>();
        List<Object> args = new java.util.ArrayList<>(List.of(Date.valueOf(de), Date.valueOf(ate)));
        String filtro = "";
        if (merchants != null) {
            if (merchants.isEmpty()) {
                return out;
            }
            filtro = " AND merchant_id IN (" + String.join(",", java.util.Collections.nCopies(merchants.size(), "?")) + ")";
            args.addAll(merchants);
        }
        jdbc.query("SELECT merchant_id, count(*), count(*) FILTER (WHERE super_cancelamento),"
                + " count(*) FILTER (WHERE super_chamado), count(*) FILTER (WHERE super_versao IS NULL OR super_versao < "
                + SuperVenda.VERSAO + ") FROM ifood_fin_venda WHERE dia BETWEEN ? AND ?" + filtro + " GROUP BY merchant_id",
                rs -> {
                    out.put(rs.getString(1), new int[]{rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)});
                }, args.toArray());
        return out;
    }

    public record PedidoSuper(String pedido, OffsetDateTime hora, boolean cancelado, boolean entregue, String codigo,
                              BigDecimal valor, boolean cancelamento, boolean chamado) {
    }

    /** Os pedidos de uma loja que contam (ou podem contar) para o Super na janela, do mais recente ao mais antigo. */
    public List<PedidoSuper> pedidosSuper(String merchantId, LocalDate de, LocalDate ate) {
        return jdbc.query("""
                SELECT short_id, criado_em, status, super_entregue, super_codigo, super_valor, super_cancelamento, super_chamado
                FROM ifood_fin_venda WHERE merchant_id = ? AND dia BETWEEN ? AND ? AND (super_cancelamento OR super_chamado)
                ORDER BY criado_em DESC""",
                (rs, i) -> new PedidoSuper(rs.getString(1), rs.getObject(2, OffsetDateTime.class),
                        "CANCELLED".equals(rs.getString(3)), rs.getBoolean(4), rs.getString(5), rs.getBigDecimal(6),
                        rs.getBoolean(7), rs.getBoolean(8)),
                merchantId, Date.valueOf(de), Date.valueOf(ate));
    }
}
