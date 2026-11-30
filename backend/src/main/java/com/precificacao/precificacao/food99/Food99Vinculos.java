package com.precificacao.precificacao.food99;

import com.precificacao.precificacao.painel.PainelRepository;
import com.precificacao.precificacao.painel.PainelService;
import com.precificacao.precificacao.reajuste.NomesParecidos;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Liga cada loja da 99 a uma loja do painel (a mesma do iFood, ou a operação do BI) para o boletim somar as duas.
 * Automático pelo nome (operações do BI com números da 99 e lojas do iFood); vínculo manual não é trocado.
 * Sem par, a loja fica só da 99 (chave "99:<shop_id>").
 */
@Service
public class Food99Vinculos {

    static final double SEMELHANCA_MINIMA = 0.9;
    public static final String MANUAL = "MANUAL";
    public static final String NOME = "NOME";
    public static final String NENHUM = "NENHUM";

    public record Vinculo(String shopId, String nome, String chave, String nomeChave, String metodo) {
    }

    record Candidato(String chave, List<String> nomes) {
    }

    private final Food99Repository repo;
    private final PainelService painel;
    private final PainelRepository painelRepo;
    private final Clock clock;

    public Food99Vinculos(Food99Repository repo, PainelService painel, PainelRepository painelRepo, Clock clock) {
        this.repo = repo;
        this.painel = painel;
        this.painelRepo = painelRepo;
        this.clock = clock;
    }

    /** Vincula pelo nome as lojas sem vínculo manual. Devolve quantas ficaram ligadas a uma loja do painel. */
    public int autoVincular() {
        List<Candidato> cands = candidatos();
        OffsetDateTime agora = OffsetDateTime.now(clock);
        int ok = 0;
        for (Food99Repository.LojaVinculo l : repo.lojasComVinculo()) {
            if (MANUAL.equals(l.metodo())) {
                ok += l.chave() != null && !l.chave().startsWith("99:") ? 1 : 0;
                continue;
            }
            String chave = escolher(l.nome(), cands);
            repo.salvarVinculo(l.shopId(), chave != null ? chave : Food99Painel.chaveSo99(l.shopId()),
                    chave != null ? NOME : NENHUM, agora);
            ok += chave != null ? 1 : 0;
        }
        return ok;
    }

    public List<Vinculo> listar() {
        Map<String, String> nomes = new LinkedHashMap<>();
        painel.opcoesLojas().forEach(o -> nomes.put(o.chave(), o.nome()));
        List<Vinculo> out = new ArrayList<>();
        for (Food99Repository.LojaVinculo l : repo.lojasComVinculo()) {
            String chave = l.chave() != null ? l.chave() : Food99Painel.chaveSo99(l.shopId());
            out.add(new Vinculo(l.shopId(), l.nome(), chave,
                    chave.startsWith("99:") ? null : nomes.getOrDefault(chave, chave), l.metodo() == null ? NENHUM : l.metodo()));
        }
        return out;
    }

    /** Lojas do painel que podem receber uma loja da 99. */
    public List<PainelService.OpcaoLoja> opcoes() {
        return painel.opcoesLojas().stream().filter(o -> !o.chave().startsWith("99:")).toList();
    }

    /** Vínculo feito na tela; chave vazia ou "99:..." = loja só da 99. */
    public void definir(String shopId, String chave) {
        boolean existe = repo.lojasComVinculo().stream().anyMatch(l -> l.shopId().equals(shopId));
        if (!existe) {
            throw new IllegalArgumentException("Loja da 99 não encontrada: " + shopId);
        }
        String alvo = chave == null || chave.isBlank() || chave.startsWith("99:") ? Food99Painel.chaveSo99(shopId) : chave.strip();
        if (!alvo.startsWith("99:") && painel.opcoesLojas().stream().noneMatch(o -> o.chave().equals(alvo))) {
            throw new IllegalArgumentException("Loja do painel não encontrada: " + alvo);
        }
        repo.salvarVinculo(shopId, alvo, MANUAL, OffsetDateTime.now(clock));
    }

    /** Lojas do painel e os nomes por que podem ser reconhecidas (operações do BI com dados da 99 primeiro). */
    List<Candidato> candidatos() {
        Map<String, List<String>> nomes = new LinkedHashMap<>();
        for (PainelRepository.OperacaoBi op : painelRepo.operacoesBi()) {
            String chave = op.merchantId() != null ? op.merchantId() : "bi:" + op.idOperacao();
            List<String> n = nomes.computeIfAbsent(chave, k -> new ArrayList<>());
            if (op.loja() != null && op.operacao() != null) {
                n.add(op.loja() + " " + op.operacao());
            }
            if (op.operacao() != null) {
                n.add(op.operacao());
            }
        }
        painelRepo.nomesLojas().forEach((m, nome) -> {
            if (nome != null) {
                nomes.computeIfAbsent(m, k -> new ArrayList<>()).add(nome);
            }
        });
        List<Candidato> out = new ArrayList<>();
        nomes.forEach((k, v) -> out.add(new Candidato(k, v)));
        return out;
    }

    /** Chave com o nome mais parecido; null se ninguém passa do mínimo ou se há empate. */
    static String escolher(String nome, List<Candidato> cands) {
        if (nome == null || nome.isBlank()) {
            return null;
        }
        String melhor = null;
        double nota = 0;
        boolean empate = false;
        for (Candidato c : cands) {
            double s = 0;
            for (String n : c.nomes()) {
                s = Math.max(s, NomesParecidos.semelhanca(nome, n));
            }
            if (s > nota + 1e-9) {
                nota = s;
                melhor = c.chave();
                empate = false;
            } else if (Math.abs(s - nota) <= 1e-9 && s > 0 && !c.chave().equals(melhor)) {
                empate = true;
            }
        }
        return nota >= SEMELHANCA_MINIMA && !empate ? melhor : null;
    }
}
