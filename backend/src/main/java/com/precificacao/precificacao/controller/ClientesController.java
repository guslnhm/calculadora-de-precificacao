package com.precificacao.precificacao.controller;

import com.precificacao.precificacao.acesso.AcessoException;
import com.precificacao.precificacao.painel.ClienteRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Clientes (donos) e as lojas de cada um: só a equipe (o filtro de acesso barra o mentorado). */
@RestController
@RequestMapping("/painel/clientes")
public class ClientesController {

    public record ClienteRequest(String nome, List<String> chaves) {
    }

    private final ClienteRepository repo;

    public ClientesController(ClienteRepository repo) {
        this.repo = repo;
    }

    @GetMapping
    public Map<String, Object> listar() {
        return Map.of("clientes", repo.listar());
    }

    @PostMapping
    public Map<String, Object> criar(@RequestBody ClienteRequest req) {
        String nome = nome(req);
        try {
            int id = repo.criar(nome, chaves(req));
            return Map.of("ok", true, "id", id);
        } catch (DuplicateKeyException e) {
            throw AcessoException.invalido("Já existe um cliente com esse nome");
        }
    }

    @PutMapping("/{id}")
    public Map<String, Object> atualizar(@PathVariable int id, @RequestBody ClienteRequest req) {
        if (!repo.existe(id)) {
            throw new AcessoException(HttpStatus.NOT_FOUND, "Cliente não encontrado");
        }
        String nome = req.nome() == null ? null : nome(req);
        try {
            repo.atualizar(id, nome, req.chaves() == null ? null : chaves(req));
        } catch (DuplicateKeyException e) {
            throw AcessoException.invalido("Já existe um cliente com esse nome");
        }
        return Map.of("ok", true);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> apagar(@PathVariable int id) {
        repo.apagar(id);
        return Map.of("ok", true);
    }

    /**
     * Cria um cliente para cada loja do BI antigo (ex.: "Brubs" com as duas unidades) e liga as lojas que ainda
     * não têm cliente. Não mexe em quem já está ligado, então pode rodar de novo sem estragar ajustes feitos à mão.
     */
    @PostMapping("/importar-bi")
    public Map<String, Object> importarBi() {
        int criados = 0;
        int ligadas = 0;
        Set<String> jaLigadas = repo.chavesComCliente();
        for (ClienteRepository.SugestaoBi s : repo.sugestoesBi()) {
            List<String> livres = s.chaves().stream().filter(c -> !jaLigadas.contains(c)).toList();
            if (livres.isEmpty()) {
                continue;
            }
            Integer id = repo.idPeloNome(s.nome());
            if (id == null) {
                id = repo.criar(s.nome(), List.of());
                criados++;
            }
            for (String c : livres) {
                if (repo.ligarSeLivre(id, c)) {
                    ligadas++;
                    jaLigadas.add(c);
                }
            }
        }
        return Map.of("criados", criados, "lojasLigadas", ligadas);
    }

    private static String nome(ClienteRequest req) {
        String n = req.nome() == null ? "" : req.nome().strip();
        if (n.isEmpty()) {
            throw AcessoException.invalido("Informe o nome do cliente");
        }
        if (n.length() > 120) {
            throw AcessoException.invalido("Nome muito longo (máximo 120 letras)");
        }
        return n;
    }

    private static List<String> chaves(ClienteRequest req) {
        if (req.chaves() == null) {
            return List.of();
        }
        List<String> out = req.chaves().stream().filter(Objects::nonNull).map(String::strip)
                .filter(c -> !c.isEmpty() && !c.contains(",") && c.length() <= 80).distinct().toList();
        if (out.size() > 200) {
            throw AcessoException.invalido("Lojas demais para um cliente");
        }
        return out;
    }
}
