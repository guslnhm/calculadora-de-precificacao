package com.precificacao.precificacao.painel.selosuper;

import com.precificacao.precificacao.ifood.IfoodException;
import com.precificacao.precificacao.ifood.IfoodProperties;
import com.precificacao.precificacao.painel.PainelRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lê, uma vez por dia, a nota e a quantidade de avaliações de cada loja ativa (API de avaliações do iFood) e guarda
 * em super_avaliacao. O boletim e a aba do Super leem daí, sem chamar o iFood a cada visita.
 */
@Component
public class AvaliacoesColeta {

    private static final Logger log = LoggerFactory.getLogger(AvaliacoesColeta.class);

    private final AvaliacoesIfoodClient cliente;
    private final SeloSuperRepository repo;
    private final PainelRepository painelRepo;
    private final IfoodProperties ifood;
    private final AtomicBoolean rodando = new AtomicBoolean(false);

    public AvaliacoesColeta(AvaliacoesIfoodClient cliente, SeloSuperRepository repo, PainelRepository painelRepo,
                            IfoodProperties ifood) {
        this.cliente = cliente;
        this.repo = repo;
        this.painelRepo = painelRepo;
        this.ifood = ifood;
    }

    public boolean configurado() {
        return cliente.configurado();
    }

    public boolean rodando() {
        return rodando.get();
    }

    @Scheduled(cron = "0 10 8 * * *", zone = "America/Sao_Paulo")
    public void diaria() {
        if (ifood.configurado() && cliente.configurado()) {
            coletar();
        }
    }

    /** Dispara em segundo plano. false se já estiver rodando. */
    public boolean disparar() {
        if (rodando.get() || !cliente.configurado()) {
            return false;
        }
        Thread t = new Thread(this::coletar, "avaliacoes-super");
        t.setDaemon(true);
        t.start();
        return true;
    }

    void coletar() {
        if (!rodando.compareAndSet(false, true)) {
            return;
        }
        int ok = 0, semAcesso = 0, erros = 0;
        try {
            List<String> lojas = painelRepo.lojasAtivas();
            for (String m : lojas) {
                String st = coletarLoja(m);
                switch (st) {
                    case "OK" -> ok++;
                    case "SEM_ACESSO" -> semAcesso++;
                    default -> erros++;
                }
            }
            log.info("Avaliações do Super: {} lojas ok, {} sem acesso, {} com erro", ok, semAcesso, erros);
        } catch (RuntimeException e) {
            log.warn("Falha na coleta de avaliações do Super: {}", e.getMessage());
        } finally {
            rodando.set(false);
        }
    }

    String coletarLoja(String merchantId) {
        try {
            AvaliacoesIfoodClient.Resumo r = cliente.resumo(merchantId);
            repo.salvarAvaliacao(new SeloSuperRepository.Avaliacao(merchantId, r.nota(), r.total(), "OK", r.fonte(), null));
            return "OK";
        } catch (IfoodException e) {
            String st = e.getStatus() == 403 || e.getStatus() == 401 ? "SEM_ACESSO" : "ERRO";
            repo.salvarAvaliacao(new SeloSuperRepository.Avaliacao(merchantId, null, null, st,
                    "HTTP " + e.getStatus() + (e.getCorpo() == null ? "" : ": " + e.getCorpo()), null));
            return st;
        } catch (RuntimeException e) {
            repo.salvarAvaliacao(new SeloSuperRepository.Avaliacao(merchantId, null, null, "ERRO", e.getMessage(), null));
            return "ERRO";
        }
    }
}
