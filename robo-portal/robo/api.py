"""Conversa com o backend do site (rotas /robo-portal/**, header X-Robo-Token)."""
from __future__ import annotations

import os

import requests


class Api:
    def __init__(self, base: str | None = None, token: str | None = None):
        self.base = (base or os.environ.get("ROBO_API", "")).rstrip("/")
        self.token = token or os.environ.get("ROBO_PORTAL_TOKEN", "")
        if not self.base or not self.token:
            raise SystemExit("Configure ROBO_API e ROBO_PORTAL_TOKEN (variáveis de ambiente ou .env).")

    def _req(self, metodo: str, caminho: str, **kw):
        r = requests.request(metodo, f"{self.base}{caminho}", headers={"X-Robo-Token": self.token}, timeout=60, **kw)
        if r.status_code == 401:
            raise SystemExit("Token do robô recusado: confira ROBO_PORTAL_TOKEN aqui e no Railway.")
        return r

    def sessao(self) -> str | None:
        r = self._req("GET", "/robo-portal/sessao")
        if r.status_code == 404:
            return None
        r.raise_for_status()
        return r.json()["storageState"]

    def salvar_sessao(self, storage_state: str) -> None:
        self._req("PUT", "/robo-portal/sessao", json={"storageState": storage_state}).raise_for_status()

    def tarefas(self) -> list[dict]:
        r = self._req("GET", "/robo-portal/tarefas")
        r.raise_for_status()
        return r.json()

    def resultados(self, itens: list[dict]) -> int:
        if not itens:
            return 0
        r = self._req("POST", "/robo-portal/resultados", json=itens)
        r.raise_for_status()
        return r.json().get("gravados", 0)

    def iniciar(self, tarefas: int) -> int:
        r = self._req("POST", "/robo-portal/execucoes", json={"tarefas": tarefas})
        r.raise_for_status()
        return r.json()["id"]

    def finalizar(self, id_: int, situacao: str, ok: int, erros: int, mensagem: str | None) -> None:
        self._req("PUT", f"/robo-portal/execucoes/{id_}",
                  json={"situacao": situacao, "ok": ok, "erros": erros, "mensagem": mensagem})


def carregar_env(caminho: str = ".env") -> None:
    """Lê um .env simples (CHAVE=valor) sem sobrescrever o que já está no ambiente."""
    if not os.path.exists(caminho):
        return
    with open(caminho, encoding="utf-8") as f:
        for linha in f:
            linha = linha.strip()
            if not linha or linha.startswith("#") or "=" not in linha:
                continue
            k, v = linha.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip())
