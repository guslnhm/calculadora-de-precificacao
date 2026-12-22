package com.precificacao.precificacao.painel.robo;

import com.precificacao.precificacao.painel.NovosMentorados;
import com.precificacao.precificacao.painel.PainelRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Robô do Portal do iFood. O robô (robo-portal/, Python + Playwright) pede as tarefas, lê o funil de conversão de
 * cada loja e período pela tela do Portal e devolve aqui. O site grava o funil e preenche a conversão (semanal e
 * mensal) e as visitas/conversão das semanas dos novos mentorados, sem sobrescrever o que alguém lançou à mão.
 */
@Service
public class RoboPortal {

    public static final String USUARIO = "robô do Portal";
    static final int SEMANAS_PARA_TRAS = 6;
    static final int MESES_PARA_TRAS = 2;

    private final JdbcTemplate jdbc;
    private final PainelRepository repo;
    private final NovosMentorados novos;
    private final String token;
    private final byte[] chave;
    private final ZoneId zona = ZoneId.of("America/Sao_Paulo");
    private final SecureRandom aleatorio = new SecureRandom();

    public RoboPortal(JdbcTemplate jdbc, PainelRepository repo, NovosMentorados novos,
                      @Value("${ROBO_PORTAL_TOKEN:}") String token, @Value("${ROBO_PORTAL_CHAVE:}") String chave) {
        this.jdbc = jdbc;
        this.repo = repo;
        this.novos = novos;
        this.token = token == null ? "" : token.strip();
        byte[] k = new byte[0];
        if (chave != null && !chave.isBlank()) {
            try {
                k = Base64.getDecoder().decode(chave.strip());
            } catch (IllegalArgumentException e) {
                k = new byte[0];
            }
        }
        this.chave = k.length == 32 ? k : null;
    }

    public boolean configurado() {
        return token.length() >= 24 && chave != null;
    }

    /** Confere o token do robô (tempo constante). */
    public boolean tokenValido(String recebido) {
        if (!configurado() || recebido == null) {
            return false;
        }
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), recebido.strip().getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ tarefas

    public record Tarefa(String chave, String nome, String tipo, LocalDate de, LocalDate ate) {
    }

    /** O que falta ler do Portal: semanas e meses sem conversão e janelas dos novos mentorados sem visitas. */
    public List<Tarefa> tarefas() {
        LocalDate hoje = LocalDate.now(zona);
        LocalDate ontem = hoje.minusDays(1);
        Map<String, String> nomes = new LinkedHashMap<>();
        jdbc.query("SELECT merchant_id, nome FROM ifood_merchant WHERE ativo ORDER BY nome",
                rs -> {
                    nomes.put(rs.getString(1), rs.getString(2));
                });
        Set<String> feitas = new HashSet<>();
        jdbc.query("SELECT chave, inicio, fim FROM painel_funil", rs -> {
            feitas.add(rs.getString(1) + "|" + rs.getDate(2) + "|" + rs.getDate(3));
        });
        Set<String> comConversao = new HashSet<>();
        jdbc.query("SELECT chave, periodo_tipo, data_inicio FROM painel_manual WHERE conversao IS NOT NULL", rs -> {
            comConversao.add(rs.getString(1) + "|" + rs.getString(2) + "|" + rs.getDate(3));
        });

        List<Tarefa> out = new ArrayList<>();
        Set<String> vistas = new HashSet<>();
        LocalDate seg = hoje.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (Map.Entry<String, String> l : nomes.entrySet()) {
            for (int i = 1; i <= SEMANAS_PARA_TRAS; i++) {
                LocalDate ini = seg.minusWeeks(i);
                if (!comConversao.contains(l.getKey() + "|SEMANAL|" + ini)) {
                    adicionar(out, vistas, feitas, new Tarefa(l.getKey(), l.getValue(), "SEMANA", ini, ini.plusDays(6)));
                }
            }
            LocalDate mes = hoje.withDayOfMonth(1);
            for (int i = 1; i <= MESES_PARA_TRAS; i++) {
                LocalDate ini = mes.minusMonths(i);
                if (!comConversao.contains(l.getKey() + "|MENSAL|" + ini)) {
                    adicionar(out, vistas, feitas, new Tarefa(l.getKey(), l.getValue(), "MES", ini, ini.with(TemporalAdjusters.lastDayOfMonth())));
                }
            }
        }
        for (NovosMentorados.Resumo r : novos.lista(false)) {
            String nome = nomes.get(r.chave());
            if (nome == null) {
                continue;
            }
            Map<LocalDate, PainelRepository.SemanaAcomp> manuais = repo.semanasAcomp(r.chave());
            for (int k = -4; k < 8; k++) {
                LocalDate ini = r.dia().plusDays(7L * k);
                LocalDate fim = ini.plusDays(6);
                if (fim.isAfter(ontem)) {
                    break;
                }
                PainelRepository.SemanaAcomp m = manuais.get(ini);
                if (m == null || m.conversao() == null) {
                    adicionar(out, vistas, feitas, new Tarefa(r.chave(), nome, "ACOMPANHAMENTO", ini, fim));
                }
            }
        }
        // os novos mentorados primeiro; depois por loja, para o robô trocar de loja uma vez só
        out.sort(Comparator.comparing((Tarefa t) -> !"ACOMPANHAMENTO".equals(t.tipo())).thenComparing(Tarefa::nome)
                .thenComparing(Tarefa::de));
        return out;
    }

    private static void adicionar(List<Tarefa> out, Set<String> vistas, Set<String> feitas, Tarefa t) {
        String k = t.chave() + "|" + t.de() + "|" + t.ate();
        if (feitas.contains(k) || !vistas.add(k)) {
            return;
        }
        out.add(t);
    }

    // ---------------------------------------------------------------- resultados

    public record Resultado(String chave, String tipo, LocalDate de, LocalDate ate, Integer visitas, Integer visualizacoes,
                            Integer sacola, Integer revisao, Integer concluidos, BigDecimal conversao) {
    }

    /** Grava o funil e preenche o que estiver vazio (ou que o próprio robô preencheu antes). */
    @Transactional
    public int registrar(List<Resultado> rs) {
        int n = 0;
        for (Resultado r : rs) {
            if (r.chave() == null || r.de() == null || r.ate() == null || r.ate().isBefore(r.de()) || r.visitas() == null) {
                continue;
            }
            BigDecimal conv = r.conversao();
            if (conv == null && r.concluidos() != null && r.visitas() > 0) {
                conv = BigDecimal.valueOf(r.concluidos()).divide(BigDecimal.valueOf(r.visitas()), 4, RoundingMode.HALF_UP);
            }
            if (conv != null && (conv.signum() < 0 || conv.compareTo(BigDecimal.ONE) > 0)) {
                continue;
            }
            jdbc.update("""
                    INSERT INTO painel_funil (chave, inicio, fim, visitas, visualizacoes, sacola, revisao, concluidos, conversao, coletado_em)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                    ON CONFLICT (chave, inicio, fim) DO UPDATE SET visitas = EXCLUDED.visitas, visualizacoes = EXCLUDED.visualizacoes,
                        sacola = EXCLUDED.sacola, revisao = EXCLUDED.revisao, concluidos = EXCLUDED.concluidos,
                        conversao = EXCLUDED.conversao, coletado_em = now()""",
                    r.chave(), Date.valueOf(r.de()), Date.valueOf(r.ate()), r.visitas(), r.visualizacoes(), r.sacola(),
                    r.revisao(), r.concluidos(), conv);
            if (conv != null) {
                boolean semana = r.de().getDayOfWeek() == DayOfWeek.MONDAY && r.ate().equals(r.de().plusDays(6));
                boolean mes = r.de().getDayOfMonth() == 1 && r.ate().equals(r.de().with(TemporalAdjusters.lastDayOfMonth()));
                if (semana) {
                    conversaoManual(r.chave(), "SEMANAL", r.de(), conv);
                }
                if (mes) {
                    conversaoManual(r.chave(), "MENSAL", r.de(), conv);
                }
                if ("ACOMPANHAMENTO".equals(r.tipo()) || r.ate().equals(r.de().plusDays(6))) {
                    acompanhamento(r.chave(), r.de(), r.visitas(), conv);
                }
            }
            n++;
        }
        return n;
    }

    /** Conversão em Valores do Portal: só se estiver vazia ou tiver sido o robô. */
    private void conversaoManual(String chave, String tipo, LocalDate inicio, BigDecimal conv) {
        jdbc.update("""
                INSERT INTO painel_manual (chave, periodo_tipo, data_inicio, conversao, atualizado_em, atualizado_por)
                VALUES (?, ?, ?, ?, now(), ?)
                ON CONFLICT (chave, periodo_tipo, data_inicio) DO UPDATE SET conversao = EXCLUDED.conversao,
                    atualizado_em = now(), atualizado_por = EXCLUDED.atualizado_por
                WHERE painel_manual.conversao IS NULL OR painel_manual.atualizado_por = EXCLUDED.atualizado_por""",
                chave, tipo, Date.valueOf(inicio), conv, USUARIO);
    }

    /** Semana do acompanhamento (novos mentorados): só se for uma janela dela e estiver vazia ou for do robô. */
    private void acompanhamento(String chave, LocalDate inicio, Integer visitas, BigDecimal conv) {
        Integer existe = jdbc.queryForObject("""
                SELECT count(*) FROM painel_acompanhamento a JOIN painel_alteracao_cardapio c
                    ON c.chave = a.chave AND c.semana = a.semana AND c.marcado
                WHERE a.chave = ? AND (? - a.dia) % 7 = 0 AND ? BETWEEN a.dia - 28 AND a.dia + 56""",
                Integer.class, chave, Date.valueOf(inicio), Date.valueOf(inicio));
        Integer semDia = jdbc.queryForObject("""
                SELECT count(*) FROM painel_alteracao_cardapio c WHERE c.chave = ? AND c.marcado
                    AND NOT EXISTS (SELECT 1 FROM painel_acompanhamento a WHERE a.chave = c.chave AND a.semana = c.semana)
                    AND (? - c.semana) % 7 = 0 AND ? BETWEEN c.semana - 28 AND c.semana + 56""",
                Integer.class, chave, Date.valueOf(inicio), Date.valueOf(inicio));
        if ((existe == null || existe == 0) && (semDia == null || semDia == 0)) {
            return;
        }
        jdbc.update("""
                INSERT INTO painel_acompanhamento_semana (chave, inicio, visitas, conversao, atualizado_por, atualizado_em)
                VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (chave, inicio) DO UPDATE SET visitas = EXCLUDED.visitas, conversao = EXCLUDED.conversao,
                    atualizado_por = EXCLUDED.atualizado_por, atualizado_em = now()
                WHERE painel_acompanhamento_semana.conversao IS NULL
                    OR painel_acompanhamento_semana.atualizado_por = EXCLUDED.atualizado_por""",
                chave, Date.valueOf(inicio), visitas, conv, USUARIO);
    }

    // ------------------------------------------------------------------ sessão

    /** Guarda a sessão do Portal (o JSON de storage state do Playwright), criptografada. */
    public void salvarSessao(String json) {
        if (chave == null) {
            throw new IllegalStateException("ROBO_PORTAL_CHAVE não configurada");
        }
        if (json == null || json.length() < 20 || json.length() > 5_000_000) {
            throw new IllegalArgumentException("Sessão inválida");
        }
        try {
            byte[] nonce = new byte[12];
            aleatorio.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(chave, "AES"), new GCMParameterSpec(128, nonce));
            byte[] cifrado = c.doFinal(json.getBytes(StandardCharsets.UTF_8));
            jdbc.update("""
                    INSERT INTO robo_portal_sessao (id, conteudo, nonce, salva_em, expirada_em) VALUES (1, ?, ?, now(), NULL)
                    ON CONFLICT (id) DO UPDATE SET conteudo = EXCLUDED.conteudo, nonce = EXCLUDED.nonce, salva_em = now(),
                        expirada_em = NULL""", cifrado, nonce);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Não deu para criptografar a sessão", e);
        }
    }

    /** A sessão em texto (só para o robô, com o token). null se não houver ou estiver expirada. */
    public String lerSessao() {
        if (chave == null) {
            return null;
        }
        List<byte[][]> l = jdbc.query("SELECT conteudo, nonce FROM robo_portal_sessao WHERE id = 1 AND expirada_em IS NULL",
                (rs, i) -> new byte[][]{rs.getBytes(1), rs.getBytes(2)});
        if (l.isEmpty()) {
            return null;
        }
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(chave, "AES"), new GCMParameterSpec(128, l.get(0)[1]));
            return new String(c.doFinal(l.get(0)[0]), StandardCharsets.UTF_8);
        } catch (java.security.GeneralSecurityException e) {
            return null;
        }
    }

    public void sessaoExpirou() {
        jdbc.update("UPDATE robo_portal_sessao SET expirada_em = now() WHERE id = 1 AND expirada_em IS NULL");
    }

    // ---------------------------------------------------------------- execuções

    public long iniciar(int tarefas) {
        Long id = jdbc.queryForObject("INSERT INTO robo_portal_execucao (tarefas) VALUES (?) RETURNING id", Long.class, tarefas);
        return id == null ? 0 : id;
    }

    public void finalizar(long id, String situacao, int ok, int erros, String mensagem) {
        String s = situacao == null ? "OK" : situacao.replaceAll("[^A-Z_]", "");
        jdbc.update("UPDATE robo_portal_execucao SET fim = now(), situacao = ?, ok = ?, erros = ?, mensagem = ? WHERE id = ?",
                s.isEmpty() ? "OK" : s.substring(0, Math.min(30, s.length())), ok, erros,
                mensagem == null ? null : mensagem.substring(0, Math.min(2000, mensagem.length())), id);
        if ("SESSAO_EXPIRADA".equals(s)) {
            sessaoExpirou();
        }
    }

    /** Para a tela (equipe): situação do robô. */
    public Map<String, Object> situacao() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("configurado", configurado());
        List<Map<String, Object>> s = jdbc.queryForList("SELECT salva_em, expirada_em FROM robo_portal_sessao WHERE id = 1");
        m.put("sessaoSalvaEm", s.isEmpty() ? null : s.get(0).get("salva_em"));
        m.put("sessaoExpiradaEm", s.isEmpty() ? null : s.get(0).get("expirada_em"));
        m.put("execucoes", jdbc.queryForList(
                "SELECT id, inicio, fim, situacao, tarefas, ok, erros, mensagem FROM robo_portal_execucao ORDER BY id DESC LIMIT 10"));
        m.put("pendentes", configurado() ? tarefas().size() : null);
        Map<String, Object> ult = jdbc.queryForList("SELECT max(coletado_em) AS em, count(*) AS n FROM painel_funil").get(0);
        m.put("funilUltimaLeitura", ult.get("em"));
        m.put("funilLeituras", ult.get("n"));
        return m;
    }
}
