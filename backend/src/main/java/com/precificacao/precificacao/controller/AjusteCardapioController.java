package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.Sessao;
import com.precificacao.precificacao.painel.PainelService;
import com.precificacao.precificacao.painel.ajuste.AjusteCardapioRepository;
import com.precificacao.precificacao.painel.ajuste.AjusteCardapioRepository.Ajuste;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * Ajustes no cardápio: marcas menores nos gráficos do boletim, várias por período, cada uma com o dia e a descrição
 * do que a consultoria ajustou. Só a equipe (o mentorado não passa nessas rotas no AuthTokenFilter).
 */
@RestController
@RequestMapping("/painel/ajustes-cardapio")
public class AjusteCardapioController {

    static final int MAX_DESCRICAO = 500;

    private final AjusteCardapioRepository repo;

    public AjusteCardapioController(AjusteCardapioRepository repo) {
        this.repo = repo;
    }

    public record AjusteRequest(String chave, LocalDate dia, String descricao) {
    }

    /** Ajustes da loja (ou de várias somadas, "a,b") entre as datas. */
    @GetMapping
    public List<Ajuste> listar(@RequestParam String chave,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        if (ate.isBefore(de) || ChronoUnit.DAYS.between(de, ate) > 3700) {
            throw new IllegalArgumentException("Intervalo de datas inválido");
        }
        return repo.listar(PainelService.chavesDoGrupo(chave), de, ate);
    }

    @PostMapping
    public Ajuste criar(@RequestBody AjusteRequest req, HttpServletRequest http) {
        if (req.chave() == null || req.chave().isBlank() || req.chave().contains(",")) {
            throw new IllegalArgumentException("Escolha uma loja (não dá para lançar em lojas somadas)");
        }
        return repo.criar(req.chave().strip(), dia(req), descricao(req), usuario(http));
    }

    @PutMapping("/{id}")
    public Ajuste editar(@PathVariable long id, @RequestBody AjusteRequest req, HttpServletRequest http) {
        return repo.editar(id, dia(req), descricao(req), usuario(http))
                .orElseThrow(() -> new IllegalArgumentException("Ajuste não encontrado"));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> excluir(@PathVariable long id) {
        return Map.of("ok", repo.excluir(id));
    }

    private static LocalDate dia(AjusteRequest req) {
        if (req.dia() == null) {
            throw new IllegalArgumentException("Informe o dia do ajuste");
        }
        if (req.dia().isAfter(LocalDate.now().plusDays(1))) {
            throw new IllegalArgumentException("O dia do ajuste não pode ser no futuro");
        }
        return req.dia();
    }

    private static String descricao(AjusteRequest req) {
        String d = req.descricao() == null ? "" : req.descricao().strip();
        if (d.isEmpty()) {
            throw new IllegalArgumentException("Escreva o que foi ajustado");
        }
        if (d.length() > MAX_DESCRICAO) {
            throw new IllegalArgumentException("Descrição com no máximo " + MAX_DESCRICAO + " caracteres");
        }
        return d;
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
