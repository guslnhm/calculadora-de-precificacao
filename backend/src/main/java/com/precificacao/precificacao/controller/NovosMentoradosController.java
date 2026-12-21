package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.painel.NovosMentorados;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Novos mentorados: acompanhamento das 8 semanas depois da alteração de cardápio. Só a equipe. */
@RestController
@RequestMapping("/painel/novos-mentorados")
public class NovosMentoradosController {

    private final NovosMentorados servico;

    public NovosMentoradosController(NovosMentorados servico) {
        this.servico = servico;
    }

    @GetMapping
    public List<NovosMentorados.Resumo> lista(@RequestParam(defaultValue = "false") boolean encerradas) {
        return servico.lista(encerradas);
    }

    @GetMapping("/{chave}")
    public NovosMentorados.Detalhe detalhe(@PathVariable String chave,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana) {
        return servico.detalhe(chave, semana);
    }

    public record DiaRequest(LocalDate semana, LocalDate dia) {
    }

    /** Dia exato da alteração (a marcação do boletim é só a semana). */
    @PutMapping("/{chave}/dia")
    public Map<String, Object> dia(@PathVariable String chave, @RequestBody DiaRequest req, HttpServletRequest http) {
        servico.salvarDia(chave, req.semana(), req.dia(), usuario(http));
        return Map.of("ok", true);
    }

    /**
     * Uma semana do acompanhamento. portal = true grava visitas e conversão (null apaga); decisao = true grava a
     * decisão e a anotação. Conversão em fração (0.1416).
     */
    public record SemanaRequest(Integer visitas, BigDecimal conversao, boolean portal, String decisao, String anotacao,
                                boolean registro) {
    }

    @PutMapping("/{chave}/semanas/{inicio}")
    public Map<String, Object> semana(@PathVariable String chave,
                                      @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
                                      @RequestBody SemanaRequest req, HttpServletRequest http) {
        servico.salvarSemana(chave, inicio, req.visitas(), req.conversao(), req.portal(), req.decisao(), req.anotacao(),
                req.registro(), usuario(http));
        return Map.of("ok", true);
    }

    private static String usuario(HttpServletRequest http) {
        Sessao s = Sessao.de(http);
        Object u = s != null ? s.nome() : http.getAttribute("usuarioNome");
        return u == null ? null : u.toString();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
    }
}
