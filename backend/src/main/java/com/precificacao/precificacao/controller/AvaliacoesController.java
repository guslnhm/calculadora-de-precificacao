package com.precificacao.precificacao.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.precificacao.precificacao.acesso.AcessoException;
import com.precificacao.precificacao.avaliacoes.AvaliacoesApp;
import com.precificacao.precificacao.ifood.IfoodException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Avaliações das lojas no iFood (módulo Review, app próprio): listar, ver detalhes, responder e acompanhar a nota.
 * Só a equipe. As respostas do iFood passam como vieram, para a tela mostrar os mesmos campos da API.
 */
@RestController
@RequestMapping("/ifood/avaliacoes")
public class AvaliacoesController {

    public record PedidoResposta(String texto) {
    }

    static final int MIN_RESPOSTA = 10;
    static final int MAX_RESPOSTA = 300;

    private final AvaliacoesApp app;

    public AvaliacoesController(AvaliacoesApp app) {
        this.app = app;
    }

    @GetMapping("/situacao")
    public Map<String, Object> situacao(HttpServletRequest http) {
        IfoodFinanceiroController.exigirEquipe(http);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configurado", app.configurado());
        out.put("homologacao", app.homologacao());
        out.put("clientId", app.clientId());
        return out;
    }

    @GetMapping("/lojas")
    public List<AvaliacoesApp.Loja> lojas(HttpServletRequest http) {
        exigir(http);
        return app.lojas();
    }

    @GetMapping("/{merchantId}/resumo")
    public JsonNode resumo(HttpServletRequest http, @PathVariable String merchantId) {
        exigir(http);
        return app.sumario(uuid(merchantId));
    }

    @GetMapping("/{merchantId}")
    public JsonNode listar(HttpServletRequest http, @PathVariable String merchantId,
                           @RequestParam(defaultValue = "1") int pagina,
                           @RequestParam(defaultValue = "20") int tamanho,
                           @RequestParam(required = false) String de,
                           @RequestParam(required = false) String ate,
                           @RequestParam(defaultValue = "false") boolean teste) {
        exigir(http);
        boolean livre = teste(teste);
        if (!livre && tamanho > AvaliacoesApp.MAX_PAGINA) {
            throw AcessoException.invalido("No máximo " + AvaliacoesApp.MAX_PAGINA + " avaliações por página");
        }
        return app.listar(uuid(merchantId), pagina, tamanho, data(de), data(ate), livre);
    }

    @GetMapping("/{merchantId}/{reviewId}")
    public JsonNode detalhe(HttpServletRequest http, @PathVariable String merchantId, @PathVariable String reviewId) {
        exigir(http);
        return app.detalhe(uuid(merchantId), uuid(reviewId));
    }

    @PostMapping("/{merchantId}/{reviewId}/resposta")
    public JsonNode responder(HttpServletRequest http, @PathVariable String merchantId, @PathVariable String reviewId,
                              @RequestBody PedidoResposta req,
                              @RequestParam(defaultValue = "false") boolean teste) {
        exigir(http);
        String texto = req == null || req.texto() == null ? "" : req.texto().strip();
        if (!teste(teste) && (texto.length() < MIN_RESPOSTA || texto.length() > MAX_RESPOSTA)) {
            throw AcessoException.invalido("A resposta precisa ter de " + MIN_RESPOSTA + " a " + MAX_RESPOSTA + " caracteres");
        }
        return app.responder(uuid(merchantId), uuid(reviewId), texto);
    }

    /**
     * Cenários da homologação (página acima do limite, texto inválido): só com o app em homologação a chamada vai
     * ao iFood sem as travas da tela, para a recusa aparecer nos logs do Developer Portal.
     */
    private boolean teste(boolean pedido) {
        if (pedido && !app.homologacao()) {
            throw AcessoException.invalido("Modo de teste só existe com o app em homologação");
        }
        return pedido;
    }

    private void exigir(HttpServletRequest http) {
        IfoodFinanceiroController.exigirEquipe(http);
        if (!app.configurado()) {
            throw new AcessoException(HttpStatus.SERVICE_UNAVAILABLE,
                    "App de avaliações não configurado (IFOOD_REV_CLIENT_ID / IFOOD_REV_CLIENT_SECRET)");
        }
    }

    /** Ids vão no caminho da chamada ao iFood: só UUID. */
    static String uuid(String id) {
        if (id == null || !id.matches("[0-9a-fA-F-]{36}")) {
            throw AcessoException.invalido("Id inválido");
        }
        return id;
    }

    /** "2026-12-01" vira início do dia em UTC; datas completas em ISO 8601 passam como vieram. */
    static String data(String d) {
        if (d == null || d.isBlank()) {
            return null;
        }
        if (d.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return d + "T00:00:00Z";
        }
        if (d.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z")) {
            return d;
        }
        throw AcessoException.invalido("Data inválida (use AAAA-MM-DD)");
    }

    /** Erro do iFood volta com o mesmo status (400, 403, 404, 409, 422, 429) e a mensagem dele, para a tela explicar. */
    @ExceptionHandler(IfoodException.class)
    public ResponseEntity<Map<String, Object>> ifood(IfoodException e) {
        LoggerFactory.getLogger(getClass()).warn("[avaliacoes] iFood recusou: {}", e.getMessage());
        int st = e.getStatus();
        HttpStatus status = st >= 400 && st < 500 ? HttpStatus.valueOf(st) : HttpStatus.BAD_GATEWAY;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("erro", "IFOOD");
        out.put("status", st);
        out.put("mensagem", mensagem(st, e.getCorpo()));
        out.put("corpo", e.getCorpo());
        return ResponseEntity.status(status).body(out);
    }

    static String mensagem(int status, String corpo) {
        String base = switch (status) {
            case 0 -> "Sem resposta do iFood (rede).";
            case 400 -> "O iFood recusou o pedido.";
            case 401, 403 -> "O app de avaliações não tem acesso a esta loja (ela precisa autorizar o app).";
            case 404 -> "Avaliação ou loja não encontrada no iFood.";
            case 409 -> "Esta avaliação não aceita mais resposta (só as que estão aguardando resposta).";
            case 422 -> "O iFood recusou o texto (sem ofensas, dados pessoais do cliente ou links).";
            case 429 -> "Muitas chamadas seguidas ao iFood; tente de novo em instantes.";
            default -> "O iFood respondeu com erro " + status + ".";
        };
        if (corpo == null || corpo.isBlank()) {
            return base;
        }
        String c = corpo.length() > 300 ? corpo.substring(0, 300) : corpo;
        return base + " Detalhe: " + c;
    }
}
