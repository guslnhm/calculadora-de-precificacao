package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.AcessoException;
import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.painel.selosuper.AvaliacoesColeta;
import com.precificacao.precificacao.painel.selosuper.SeloSuperService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** Selo Super do iFood: situação de uma loja (boletim), de todas (aba da equipe) e registro do nível do dia 10. */
@RestController
@RequestMapping("/painel/super")
public class SeloSuperController {

    public record PedidoNivel(String chave, LocalDate competencia, Integer nivel) {
    }

    private final SeloSuperService service;
    private final AvaliacoesColeta avaliacoes;
    private final com.precificacao.precificacao.painel.selosuper.CalibracaoCancelamentos calibracao;

    public SeloSuperController(SeloSuperService service, AvaliacoesColeta avaliacoes,
                               com.precificacao.precificacao.painel.selosuper.CalibracaoCancelamentos calibracao) {
        this.service = service;
        this.avaliacoes = avaliacoes;
        this.calibracao = calibracao;
    }

    /** Cancelamentos: relatório (origem/motivo) x API Sales (código/reembolso) das mesmas vendas. Equipe. */
    @GetMapping("/calibrar-cancelamentos")
    public Map<String, Object> calibrar(HttpServletRequest http,
                                        @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso =
                                                org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate de,
                                        @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso =
                                                org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate ate) {
        IfoodFinanceiroController.exigirEquipe(http);
        return calibracao.calibrar(de, ate);
    }

    /** Uma loja. O mentorado só vê as dele (conferido no AuthTokenFilter). */
    @GetMapping
    public SeloSuperService.LojaSuper loja(@RequestParam String chave) {
        if (chave.isBlank() || chave.contains(",")) {
            throw AcessoException.invalido("Escolha uma loja");
        }
        return service.loja(chave);
    }

    @GetMapping("/carteira")
    public SeloSuperService.Carteira carteira(HttpServletRequest http) {
        IfoodFinanceiroController.exigirEquipe(http);
        return service.carteira();
    }

    @PutMapping("/nivel")
    public Map<String, Object> nivel(HttpServletRequest http, @RequestBody PedidoNivel req) {
        IfoodFinanceiroController.exigirEquipe(http);
        if (req.chave() == null || req.chave().isBlank() || req.competencia() == null) {
            throw AcessoException.invalido("Informe a loja e a competência");
        }
        try {
            service.salvarNivel(req.chave(), req.competencia(), req.nivel(), Sessao.de(http).email());
        } catch (IllegalArgumentException e) {
            throw AcessoException.invalido(e.getMessage());
        }
        return Map.of("ok", true);
    }

    /** Lê de novo as avaliações de todas as lojas (em segundo plano). */
    @PostMapping("/avaliacoes/coletar")
    public Map<String, Object> coletarAvaliacoes(HttpServletRequest http) {
        IfoodFinanceiroController.exigirEquipe(http);
        return Map.of("iniciada", avaliacoes.disparar(), "configurado", avaliacoes.configurado());
    }
}
