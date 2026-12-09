package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.AcessoException;
import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.painel.dia.DiaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** Visão do dia (ontem por padrão): uma loja e a carteira. O mentorado só vê as lojas dele. */
@RestController
@RequestMapping("/painel/dia")
public class DiaController {

    private final DiaService service;

    public DiaController(DiaService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> loja(@RequestParam String chave,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia) {
        if (chave.isBlank()) {
            throw AcessoException.invalido("Escolha uma loja");
        }
        return service.loja(chave, limitar(dia));
    }

    @GetMapping("/carteira")
    public Map<String, Object> carteira(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia,
                                        HttpServletRequest http) {
        Sessao s = Sessao.de(http);
        return service.carteira(limitar(dia), s != null && s.mentorado() ? s.lojas() : null);
    }

    /** Sem dia, ou um dia que ainda não terminou: ontem. */
    private LocalDate limitar(LocalDate dia) {
        LocalDate ontem = service.ontem();
        return dia == null || dia.isAfter(ontem) ? ontem : dia;
    }
}
