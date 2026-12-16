package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.lojaifood.VinculoLojasService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Lojas da calculadora ligadas às unidades do iFood (só a equipe: o mentorado não chega aqui). */
@RestController
@RequestMapping("/lojas-ifood")
public class VinculoLojasController {

    private final VinculoLojasService service;

    public VinculoLojasController(VinculoLojasService service) {
        this.service = service;
    }

    public record VincularRequest(List<String> merchantIds, String principal) {
    }

    public record CriarRequest(String merchantId) {
    }

    @GetMapping
    public VinculoLojasService.Painel painel() {
        return service.painel();
    }

    @PutMapping("/{lojaId}")
    public VinculoLojasService.Painel vincular(@PathVariable long lojaId, @RequestBody VincularRequest req) {
        service.vincular(lojaId, req.merchantIds() == null ? List.of() : req.merchantIds(), req.principal());
        return service.painel();
    }

    @PostMapping("/aceitar-sugestoes")
    public Map<String, Object> aceitar() {
        int n = service.aceitarSugestoes();
        return Map.of("lojas", n, "painel", service.painel());
    }

    @PostMapping("/criar")
    public Map<String, Object> criar(@RequestBody CriarRequest req) {
        long id = service.criarDoIfood(req.merchantId());
        return Map.of("lojaId", id, "painel", service.painel());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> recusado(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("erro", "RECUSADO", "mensagem", e.getMessage()));
    }
}
