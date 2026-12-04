package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.painel.custos.CustosService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Custos da plataforma × investimento em marketing de uma loja (ou grupo "a,b") no período. */
@RestController
@RequestMapping("/painel")
public class CustosController {

    private final CustosService custos;

    public CustosController(CustosService custos) {
        this.custos = custos;
    }

    @GetMapping("/custos")
    public CustosService.Custos custos(@RequestParam String chave,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        if (fim.isBefore(inicio) || inicio.plusDays(400).isBefore(fim)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Período inválido");
        }
        return custos.custos(chave, inicio, fim);
    }
}
