package com.precificacao.precificacao.cardapio;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Como cada loja recebe o aviso de item pausado no WhatsApp: só os campeões de venda (top 5) ou qualquer item pausado
 * (com o indicador de quando é do top 5). Loja sem escolha segue o padrão da configuração.
 */
@Service
public class ModoAvisoItens {

    public static final String CAMPEOES = "CAMPEOES";
    public static final String TODOS = "TODOS";

    private final JdbcTemplate jdbc;
    private final ItensProperties cfg;

    public ModoAvisoItens(JdbcTemplate jdbc, ItensProperties cfg) {
        this.jdbc = jdbc;
        this.cfg = cfg;
    }

    public record Loja(String merchantId, String nome, String modo, boolean padrao, String atualizadoPor) {
    }

    /** Padrão de quem nunca escolheu: MONITOR_ITENS_AVISAR_PAUSAS=true → todos; senão, só campeões. */
    public String padrao() {
        return cfg.avisarPausas() ? TODOS : CAMPEOES;
    }

    public String modo(String merchantId) {
        List<String> m = jdbc.queryForList("SELECT modo FROM ifood_item_aviso_modo WHERE merchant_id = ?", String.class, merchantId);
        return m.isEmpty() ? padrao() : m.get(0);
    }

    /** Todas as lojas do iFood com o modo de cada uma. */
    public List<Loja> lojas() {
        Map<String, String[]> salvos = new HashMap<>();
        jdbc.query("SELECT merchant_id, modo, atualizado_por FROM ifood_item_aviso_modo",
                rs -> {
                    salvos.put(rs.getString(1), new String[]{rs.getString(2), rs.getString(3)});
                });
        List<Loja> out = new ArrayList<>();
        jdbc.query("SELECT merchant_id, COALESCE(NULLIF(nome, ''), merchant_id) FROM ifood_merchant WHERE ativo ORDER BY 2",
                rs -> {
                    String id = rs.getString(1);
                    String[] s = salvos.get(id);
                    out.add(new Loja(id, rs.getString(2), s == null ? padrao() : s[0], s == null, s == null ? null : s[1]));
                });
        return out;
    }

    public Loja salvar(String merchantId, String modo, String usuario) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new IllegalArgumentException("Escolha a loja");
        }
        String m = modo == null ? "" : modo.trim().toUpperCase();
        if (!CAMPEOES.equals(m) && !TODOS.equals(m)) {
            throw new IllegalArgumentException("Modo inválido: use CAMPEOES ou TODOS");
        }
        jdbc.update("""
                INSERT INTO ifood_item_aviso_modo (merchant_id, modo, atualizado_por, atualizado_em) VALUES (?, ?, ?, now())
                ON CONFLICT (merchant_id) DO UPDATE SET modo = EXCLUDED.modo, atualizado_por = EXCLUDED.atualizado_por,
                    atualizado_em = now()""", merchantId, m, usuario);
        List<String> nome = jdbc.queryForList("SELECT COALESCE(NULLIF(nome, ''), merchant_id) FROM ifood_merchant WHERE merchant_id = ?",
                String.class, merchantId);
        return new Loja(merchantId, nome.isEmpty() ? merchantId : nome.get(0), m, false, usuario);
    }
}
