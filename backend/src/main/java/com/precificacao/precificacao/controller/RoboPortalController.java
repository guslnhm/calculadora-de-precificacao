package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.painel.robo.RoboPortal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Rotas do robô do Portal do iFood (/robo-portal/**, header X-Robo-Token = ROBO_PORTAL_TOKEN) e a situação dele
 * para a equipe (/painel/robo-portal, login normal).
 */
@RestController
public class RoboPortalController {

    private final RoboPortal robo;

    public RoboPortalController(RoboPortal robo) {
        this.robo = robo;
    }

    private void autenticar(HttpServletRequest http) {
        if (!robo.tokenValido(http.getHeader("X-Robo-Token"))) {
            throw new NaoAutorizado();
        }
    }

    static class NaoAutorizado extends RuntimeException {
    }

    @GetMapping("/robo-portal/tarefas")
    public List<RoboPortal.Tarefa> tarefas(HttpServletRequest http) {
        autenticar(http);
        return robo.tarefas();
    }

    @PostMapping("/robo-portal/resultados")
    public Map<String, Object> resultados(HttpServletRequest http, @RequestBody List<RoboPortal.Resultado> rs) {
        autenticar(http);
        if (rs.size() > 500) {
            throw new IllegalArgumentException("No máximo 500 resultados por vez");
        }
        return Map.of("gravados", robo.registrar(rs));
    }

    public record SessaoRequest(String storageState) {
    }

    /** O script de login (no computador de quem entrou no Portal) manda a sessão para cá. */
    @PutMapping("/robo-portal/sessao")
    public Map<String, Object> salvarSessao(HttpServletRequest http, @RequestBody SessaoRequest req) {
        autenticar(http);
        robo.salvarSessao(req.storageState());
        return Map.of("ok", true);
    }

    @GetMapping("/robo-portal/sessao")
    public ResponseEntity<Map<String, Object>> sessao(HttpServletRequest http) {
        autenticar(http);
        String s = robo.lerSessao();
        return s == null ? ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("erro", "Sem sessão válida: rode o login de novo"))
                : ResponseEntity.ok(Map.of("storageState", s));
    }

    public record InicioRequest(int tarefas) {
    }

    @PostMapping("/robo-portal/execucoes")
    public Map<String, Object> iniciar(HttpServletRequest http, @RequestBody InicioRequest req) {
        autenticar(http);
        return Map.of("id", robo.iniciar(req.tarefas()));
    }

    public record FimRequest(String situacao, int ok, int erros, String mensagem) {
    }

    @PutMapping("/robo-portal/execucoes/{id}")
    public Map<String, Object> finalizar(HttpServletRequest http, @PathVariable long id, @RequestBody FimRequest req) {
        autenticar(http);
        robo.finalizar(id, req.situacao(), req.ok(), req.erros(), req.mensagem());
        return Map.of("ok", true);
    }

    /** Para a tela "Dados e coleta" (equipe). */
    @GetMapping("/painel/robo-portal")
    public Map<String, Object> situacao() {
        return robo.situacao();
    }

    @ExceptionHandler(NaoAutorizado.class)
    public ResponseEntity<Map<String, String>> naoAutorizado() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("erro", "Token do robô inválido ou não configurado"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalido(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> semConfig(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("erro", e.getMessage()));
    }
}
