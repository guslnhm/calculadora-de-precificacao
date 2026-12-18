package com.precificacao.precificacao.cmv;

import com.precificacao.precificacao.entity.Loja;
import com.precificacao.precificacao.repository.LojaRepository;
import com.precificacao.precificacao.service.precificacao.CalculadoraPrecoIfood;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Controle de CMV por loja: itens com o CMV (editável a qualquer momento, com histórico), o preço no iFood,
 * CMV % e lucro estimado, e a marca de "não será mais comercializado".
 */
@Service
public class CmvService {

    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private final JdbcTemplate jdbc;
    private final LojaRepository lojas;
    private final CmvHistorico historico;
    private final com.precificacao.precificacao.cardapio.CardapioRepository cardapios;

    public CmvService(JdbcTemplate jdbc, LojaRepository lojas, CmvHistorico historico,
                      com.precificacao.precificacao.cardapio.CardapioRepository cardapios) {
        this.jdbc = jdbc;
        this.lojas = lojas;
        this.historico = historico;
        this.cardapios = cardapios;
    }

    public record OutraUnidade(String nome, BigDecimal preco) {
    }

    public record LojaResumo(long id, String nome) {
    }

    public record Unidade(String merchantId, String nome, boolean principal) {
    }

    /**
     * @param precoIfoodAgora preço atual no iFood (unidade principal), pela última leitura do cardápio
     * @param alertaPreco     MUDOU (preço da calculadora diferente do iFood), NOVO (calculadora sem preço) ou null
     * @param outrasUnidades  unidades da rede com preço diferente da principal
     */
    public record ItemCmv(long id, String nome, BigDecimal cmv, BigDecimal precoIfood, BigDecimal cmvPercentual,
                          BigDecimal lucroPercentual, OffsetDateTime cmvAtualizadoEm, boolean comercializado,
                          boolean doIfood, BigDecimal precoIfoodAgora, String alertaPreco, List<OutraUnidade> outrasUnidades) {
    }

    public record LojaCmv(long id, String nome, List<Unidade> unidades, boolean percentuaisDefinidos,
                          List<ItemCmv> itens, Map<String, Object> resumo, OffsetDateTime cardapioLidoEm) {
    }

    /** Lojas que o usuário pode ver: todas (equipe) ou só as permitidas (mentorado). */
    public List<LojaResumo> lojas(Collection<Long> permitidas) {
        List<LojaResumo> todas = jdbc.query("SELECT id, nome FROM lojas WHERE ativo ORDER BY nome",
                (rs, i) -> new LojaResumo(rs.getLong(1), rs.getString(2)));
        return permitidas == null ? todas : todas.stream().filter(l -> permitidas.contains(l.id())).toList();
    }

    /** Lojas da calculadora ligadas às unidades do iFood (chaves do painel = merchantId) do mentorado. */
    public java.util.Set<Long> lojasDasChaves(Collection<String> chaves) {
        if (chaves == null || chaves.isEmpty()) {
            return java.util.Set.of();
        }
        List<String> ms = chaves.stream().filter(c -> c != null && !c.startsWith("bi:")).toList();
        if (ms.isEmpty()) {
            return java.util.Set.of();
        }
        return new java.util.HashSet<>(jdbc.queryForList("SELECT DISTINCT loja_id FROM loja_ifood WHERE ativo AND merchant_id IN ("
                + String.join(",", java.util.Collections.nCopies(ms.size(), "?")) + ")", Long.class, ms.toArray()));
    }

    public LojaCmv loja(long lojaId) {
        Loja loja = lojas.findById(lojaId).filter(l -> Boolean.TRUE.equals(l.getAtivo()))
                .orElseThrow(() -> new IllegalArgumentException("Loja não encontrada"));
        CalculadoraPrecoIfood.Percentuais p = CalculadoraPrecoIfood.Percentuais.daLoja(loja);
        boolean comPercentuais = p.somaCustos().signum() > 0;
        List<Unidade> unidades = jdbc.query("""
                SELECT li.merchant_id, COALESCE(m.nome, li.nome_ifood, li.merchant_id), li.principal
                FROM loja_ifood li LEFT JOIN ifood_merchant m ON m.merchant_id = li.merchant_id
                WHERE li.loja_id = ? AND li.ativo ORDER BY li.principal DESC, 2""",
                (rs, i) -> new Unidade(rs.getString(1), rs.getString(2), rs.getBoolean(3)), lojaId);
        // preço atual no iFood: unidade principal (e as outras, só para avisar diferença)
        List<PrecosIfood.ItemCalc> calc = jdbc.query("SELECT id, nome_item FROM itens WHERE loja_id = ? AND ativo",
                (rs, i) -> new PrecosIfood.ItemCalc(rs.getLong(1), rs.getString(2)), lojaId);
        Map<String, Map<Long, PrecosIfood.Preco>> porUnidade = new LinkedHashMap<>();
        OffsetDateTime lidoEm = null;
        for (Unidade u : unidades) {
            var c = cardapios.cardapio(u.merchantId()).orElse(null);
            if (c == null) {
                continue;
            }
            if (u.principal() || lidoEm == null) {
                lidoEm = u.principal() ? c.lidoEm() : lidoEm == null ? c.lidoEm() : lidoEm;
            }
            Map<String, Long> vinc = new java.util.HashMap<>();
            jdbc.query("""
                    SELECT ifood_id, item_id FROM item_ifood_vinculo
                    WHERE merchant_id = ? AND tipo = 'ITEM' AND item_id IS NOT NULL AND NOT ignorado""",
                    rs -> {
                        vinc.put(rs.getString(1), rs.getLong(2));
                    }, u.merchantId());
            porUnidade.put(u.merchantId(), PrecosIfood.precos(calc, c, vinc));
        }
        String principal = unidades.isEmpty() ? null : unidades.get(0).merchantId();
        Map<String, String> nomeUnidade = new java.util.HashMap<>();
        unidades.forEach(u -> nomeUnidade.put(u.merchantId(), u.nome()));

        List<ItemCmv> itens = jdbc.query("""
                SELECT i.id, i.nome_item, i.cmv, i.preco_venda_atual_ifood, i.frete, i.comercializado,
                       (SELECT max(h.criado_em) FROM item_cmv_historico h WHERE h.item_id = i.id) cmv_em,
                       EXISTS (SELECT 1 FROM item_ifood_vinculo v WHERE v.item_id = i.id AND NOT v.ignorado) do_ifood
                FROM itens i WHERE i.loja_id = ? AND i.ativo ORDER BY lower(i.nome_item)""", (rs, i) -> {
            BigDecimal cmv = semCusto(rs.getBigDecimal(3));
            BigDecimal preco = rs.getBigDecimal(4);
            BigDecimal pct = cmv == null || preco == null || preco.signum() <= 0 ? null
                    : cmv.multiply(CEM).divide(preco, 1, RoundingMode.HALF_UP);
            BigDecimal lucro = cmv == null || !comPercentuais ? null
                    : CalculadoraPrecoIfood.margemPercentual(preco, cmv, rs.getBigDecimal(5), p);
            long id = rs.getLong(1);
            PrecosIfood.Preco agora = principal == null ? null : porUnidade.getOrDefault(principal, Map.of()).get(id);
            BigDecimal precoAgora = agora == null ? null : agora.preco();
            String alerta = precoAgora == null ? null : preco == null ? "NOVO"
                    : preco.compareTo(precoAgora) != 0 ? "MUDOU" : null;
            List<OutraUnidade> outras = new ArrayList<>();
            if (precoAgora != null) {
                porUnidade.forEach((m, mp) -> {
                    PrecosIfood.Preco p2 = mp.get(id);
                    if (!m.equals(principal) && p2 != null && p2.preco().compareTo(precoAgora) != 0) {
                        outras.add(new OutraUnidade(nomeUnidade.get(m), p2.preco()));
                    }
                });
            }
            return new ItemCmv(id, rs.getString(2), cmv, preco, pct,
                    lucro == null ? null : lucro.setScale(1, RoundingMode.HALF_UP),
                    rs.getObject(7, OffsetDateTime.class), rs.getBoolean(6), rs.getBoolean(8) || agora != null,
                    precoAgora, alerta, outras);
        }, lojaId);

        List<ItemCmv> vendendo = itens.stream().filter(ItemCmv::comercializado).toList();
        long semCmv = vendendo.stream().filter(x -> x.cmv() == null).count();
        OffsetDateTime limite = OffsetDateTime.now().minusDays(30);
        long antigos = vendendo.stream().filter(x -> x.cmv() != null && x.cmvAtualizadoEm() != null
                && x.cmvAtualizadoEm().isBefore(limite)).count();
        BigDecimal somaCmv = BigDecimal.ZERO, somaPreco = BigDecimal.ZERO;
        for (ItemCmv x : vendendo) {
            if (x.cmvPercentual() != null) {
                somaCmv = somaCmv.add(x.cmv());
                somaPreco = somaPreco.add(x.precoIfood());
            }
        }
        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("vendendo", vendendo.size());
        resumo.put("naoComercializados", itens.size() - vendendo.size());
        resumo.put("semCmv", semCmv);
        resumo.put("cmvMedio", somaPreco.signum() == 0 ? null : somaCmv.multiply(CEM).divide(somaPreco, 1, RoundingMode.HALF_UP));
        resumo.put("cmvAntigo", antigos);
        resumo.put("precoMudou", vendendo.stream().filter(x -> "MUDOU".equals(x.alertaPreco())).count());
        resumo.put("precoNovo", vendendo.stream().filter(x -> "NOVO".equals(x.alertaPreco())).count());
        return new LojaCmv(loja.getId(), loja.getNome(), unidades, comPercentuais, itens, resumo, lidoEm);
    }

    /**
     * Traz para a calculadora o preço atual do iFood (unidade principal) dos itens pedidos, ou de todos os itens à
     * venda com alerta de preço quando {@code itemIds} é null. Devolve quantos preços mudaram.
     */
    @Transactional
    public int atualizarPrecos(long lojaId, Collection<Long> itemIds) {
        historico.marcarUsuarioDaTransacao();   // a linha de preço no histórico sai com o nome de quem atualizou
        int n = 0;
        for (ItemCmv i : loja(lojaId).itens()) {
            if (i.alertaPreco() == null || !i.comercializado() || (itemIds != null && !itemIds.contains(i.id()))) {
                continue;
            }
            n += jdbc.update("UPDATE itens SET preco_venda_atual_ifood = ?, atualizado_em = now() WHERE id = ?",
                    i.precoIfoodAgora(), i.id());
        }
        return n;
    }

    public long lojaDoItem(long itemId) {
        List<Long> l = jdbc.queryForList("SELECT loja_id FROM itens WHERE id = ? AND ativo", Long.class, itemId);
        if (l.isEmpty()) {
            throw new IllegalArgumentException("Item não encontrado");
        }
        return l.get(0);
    }

    @Transactional
    public void salvarCmv(long itemId, BigDecimal cmv) {
        if (cmv != null && cmv.signum() < 0) {
            throw new IllegalArgumentException("O CMV não pode ser negativo");
        }
        BigDecimal novo = cmv == null ? null : cmv.setScale(2, RoundingMode.HALF_UP);
        BigDecimal antes = semCusto(jdbc.queryForObject("SELECT cmv FROM itens WHERE id = ?", BigDecimal.class, itemId));
        jdbc.update("UPDATE itens SET cmv = ?, atualizado_em = now() WHERE id = ?", novo == null ? BigDecimal.ZERO : novo, itemId);
        historico.registrar(itemId, novo, antes, CmvHistorico.MANUAL);
    }

    public void comercializado(long itemId, boolean valor) {
        jdbc.update("UPDATE itens SET comercializado = ?, atualizado_em = now() WHERE id = ?", valor, itemId);
    }

    @Transactional
    public long novoItem(long lojaId, String nome, BigDecimal cmv, BigDecimal precoIfood) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("Informe o nome do item");
        }
        String n = nome.strip();
        Integer existe = jdbc.queryForObject("""
                SELECT count(*) FROM itens WHERE loja_id = ? AND ativo AND lower(nome_item) = lower(?)""",
                Integer.class, lojaId, n);
        if (existe != null && existe > 0) {
            throw new IllegalArgumentException("Já existe um item com esse nome nesta loja");
        }
        BigDecimal c = cmv == null ? null : cmv.setScale(2, RoundingMode.HALF_UP);
        Long id = jdbc.queryForObject("""
                INSERT INTO itens (loja_id, nome_item, cmv, preco_venda_atual_ifood, ativo, comercializado,
                                   criado_em, atualizado_em)
                VALUES (?, ?, ?, ?, true, true, now(), now()) RETURNING id""", Long.class,
                lojaId, n.length() > 150 ? n.substring(0, 150) : n, c == null ? BigDecimal.ZERO : c, precoIfood);
        historico.registrar(id, c, null, CmvHistorico.CADASTRO);
        return id;
    }

    /** CMV 0 = ainda sem custo (o banco não aceita vazio; a importação do iFood também grava 0). */
    static BigDecimal semCusto(BigDecimal cmv) {
        return cmv == null || cmv.signum() == 0 ? null : cmv;
    }

    public List<CmvHistorico.Mudanca> historico(long itemId) {
        return new ArrayList<>(historico.doItem(itemId));
    }
}
