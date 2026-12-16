package com.precificacao.precificacao.lojaifood;

import com.precificacao.precificacao.reajuste.ReajusteRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Liga as lojas da calculadora às unidades do iFood (uma loja pode agrupar várias unidades de uma rede).
 * Lojas que já existem só são ligadas: nada do cardápio é importado. A unidade principal é a que manda no preço.
 */
@Service
public class VinculoLojasService {

    private final JdbcTemplate jdbc;
    private final ReajusteRepository reajuste;

    public VinculoLojasService(JdbcTemplate jdbc, ReajusteRepository reajuste) {
        this.jdbc = jdbc;
        this.reajuste = reajuste;
    }

    public record UnidadeLigada(String merchantId, String nome, boolean principal, int pedidosSemana) {
    }

    public record Sugestao(String merchantId, String nome, BigDecimal nota, int pedidosSemana) {
    }

    public record LojaVinculo(long id, String nome, int itens, List<UnidadeLigada> unidades, List<Sugestao> sugestoes) {
    }

    public record SemCadastro(String merchantId, String nome, int pedidosSemana) {
    }

    public record Painel(List<LojaVinculo> lojas, List<SemCadastro> semCadastro, Map<String, Integer> resumo) {
    }

    /** As lojas da calculadora, as unidades ligadas a cada uma, as sugestões pelo nome e as unidades sem loja. */
    public Painel painel() {
        Map<String, Integer> pedidos = pedidosSemana();
        Map<Long, Integer> itens = new HashMap<>();
        jdbc.query("SELECT loja_id, count(*) FROM itens WHERE ativo GROUP BY loja_id",
                rs -> {
                    itens.put(rs.getLong(1), rs.getInt(2));
                });
        List<SugestaoLojas.Loja> lojas = jdbc.query("SELECT id, nome FROM lojas WHERE ativo ORDER BY nome",
                (rs, i) -> new SugestaoLojas.Loja(rs.getLong(1), rs.getString(2)));
        Map<Long, List<UnidadeLigada>> ligadas = new HashMap<>();
        Set<String> ocupadas = new java.util.HashSet<>();
        jdbc.query("""
                SELECT li.loja_id, li.merchant_id, COALESCE(m.nome, li.nome_ifood, li.merchant_id), li.principal
                FROM loja_ifood li LEFT JOIN ifood_merchant m ON m.merchant_id = li.merchant_id
                WHERE li.ativo ORDER BY li.principal DESC, 3""", rs -> {
            String m = rs.getString(2);
            ocupadas.add(m);
            ligadas.computeIfAbsent(rs.getLong(1), x -> new ArrayList<>())
                    .add(new UnidadeLigada(m, rs.getString(3), rs.getBoolean(4), pedidos.getOrDefault(m, 0)));
        });
        List<SugestaoLojas.Unidade> livres = jdbc.query(
                "SELECT merchant_id, nome FROM ifood_merchant WHERE ativo ORDER BY nome",
                (rs, i) -> new SugestaoLojas.Unidade(rs.getString(1), rs.getString(2))).stream()
                .filter(u -> !ocupadas.contains(u.merchantId())).toList();
        Map<String, double[]> sug = SugestaoLojas.sugerir(lojas, livres);

        Map<Long, List<Sugestao>> sugPorLoja = new HashMap<>();
        List<SemCadastro> sem = new ArrayList<>();
        for (SugestaoLojas.Unidade u : livres) {
            double[] s = sug.get(u.merchantId());
            int ped = pedidos.getOrDefault(u.merchantId(), 0);
            if (s == null) {
                sem.add(new SemCadastro(u.merchantId(), u.nome(), ped));
            } else {
                sugPorLoja.computeIfAbsent((long) s[0], x -> new ArrayList<>()).add(new Sugestao(u.merchantId(), u.nome(),
                        BigDecimal.valueOf(s[1]).setScale(2, RoundingMode.HALF_UP), ped));
            }
        }
        sem.sort(Comparator.comparingInt(SemCadastro::pedidosSemana).reversed().thenComparing(SemCadastro::nome));

        List<LojaVinculo> out = new ArrayList<>();
        int comLigacao = 0, comSugestao = 0;
        for (SugestaoLojas.Loja l : lojas) {
            List<UnidadeLigada> us = ligadas.getOrDefault(l.id(), List.of());
            List<Sugestao> ss = new ArrayList<>(sugPorLoja.getOrDefault(l.id(), List.of()));
            ss.sort(Comparator.comparing(Sugestao::nota).reversed().thenComparing(Sugestao::nome));
            comLigacao += us.isEmpty() ? 0 : 1;
            comSugestao += ss.isEmpty() ? 0 : 1;
            out.add(new LojaVinculo(l.id(), l.nome(), itens.getOrDefault(l.id(), 0), us, ss));
        }
        Map<String, Integer> resumo = new LinkedHashMap<>();
        resumo.put("lojas", lojas.size());
        resumo.put("ligadas", comLigacao);
        resumo.put("comSugestao", comSugestao);
        resumo.put("semCadastro", sem.size());
        return new Painel(out, sem, resumo);
    }

    /**
     * Define as unidades do iFood da loja (tira de outra loja, se estiverem lá) e a principal. Sem principal
     * informada: mantém a atual, se continuar; senão, a unidade com mais pedidos na última semana.
     */
    @Transactional
    public void vincular(long lojaId, Collection<String> merchantIds, String principal) {
        exigirLoja(lojaId);
        Set<String> ms = new LinkedHashSet<>(merchantIds);
        List<String> antes = jdbc.queryForList("SELECT merchant_id FROM loja_ifood WHERE loja_id = ? AND principal",
                String.class, lojaId);
        reajuste.vincularLojas(lojaId, ms);
        if (ms.isEmpty()) {
            return;
        }
        String p = principal != null && ms.contains(principal) ? principal
                : antes.stream().filter(ms::contains).findFirst().orElse(null);
        if (p == null) {
            Map<String, Integer> ped = pedidosSemana();
            p = ms.stream().max(Comparator.comparingInt(m -> ped.getOrDefault(m, 0))).orElseThrow();
        }
        jdbc.update("UPDATE loja_ifood SET principal = (merchant_id = ?), atualizado_em = now() WHERE loja_id = ?", p, lojaId);
    }

    /** Aceita todas as sugestões pelo nome (soma às unidades que a loja já tem). Devolve quantas lojas mudaram. */
    @Transactional
    public int aceitarSugestoes() {
        int n = 0;
        for (LojaVinculo l : painel().lojas()) {
            if (l.sugestoes().isEmpty()) {
                continue;
            }
            List<String> ms = new ArrayList<>(l.unidades().stream().map(UnidadeLigada::merchantId).toList());
            l.sugestoes().forEach(s -> ms.add(s.merchantId()));
            vincular(l.id(), ms, null);
            n++;
        }
        return n;
    }

    /** Cria uma loja na calculadora a partir de uma unidade do iFood (nome da marca) e já liga. */
    @Transactional
    public long criarDoIfood(String merchantId) {
        String nome = jdbc.queryForList("SELECT nome FROM ifood_merchant WHERE merchant_id = ?", String.class, merchantId)
                .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Loja do iFood não encontrada"));
        Integer ligada = jdbc.queryForObject("SELECT count(*) FROM loja_ifood WHERE merchant_id = ? AND ativo",
                Integer.class, merchantId);
        if (ligada != null && ligada > 0) {
            throw new IllegalArgumentException("Esta loja do iFood já está ligada a uma loja da calculadora");
        }
        String marca = SugestaoLojas.marca(nome);
        if (marca.length() > 150) {
            marca = marca.substring(0, 150);
        }
        Long id = jdbc.queryForObject("""
                INSERT INTO lojas (nome, ativo, criado_em, atualizado_em, ifood_frete_padrao, ifood_modo_cupom,
                                   ifood_arredondamento)
                VALUES (?, true, now(), now(), 0, 'BASE', 'NENHUM') RETURNING id""", Long.class, marca);
        jdbc.update("""
                INSERT INTO loja_plataforma (loja_id, plataforma, ativo) VALUES (?, 'IFOOD', true)
                ON CONFLICT (loja_id, plataforma) DO UPDATE SET ativo = true""", id);
        vincular(id, List.of(merchantId), merchantId);
        return id;
    }

    private void exigirLoja(long lojaId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lojas WHERE id = ? AND ativo", Integer.class, lojaId);
        if (n == null || n == 0) {
            throw new IllegalArgumentException("Loja não encontrada");
        }
    }

    /** Pedidos concluídos de cada unidade nos últimos 7 dias (API de vendas do iFood). */
    private Map<String, Integer> pedidosSemana() {
        Map<String, Integer> out = new HashMap<>();
        jdbc.query("""
                SELECT merchant_id, count(*) FROM ifood_fin_venda
                WHERE dia >= current_date - 7 AND status <> 'CANCELLED' GROUP BY merchant_id""", rs -> {
            out.put(rs.getString(1), rs.getInt(2));
        });
        return out;
    }
}
