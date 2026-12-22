"""Login no Portal do iFood para o robô. Rode no SEU computador:

    python login.py

Abre uma janela do navegador no Portal. Entre com o seu usuário normalmente (o robô não vê nem guarda a senha),
escolha "Portal do Parceiro" e espere a página inicial carregar. O script então manda a sessão (criptografada no
servidor) para o site, e o robô passa a usá-la até expirar.
"""
from __future__ import annotations

import json
import time

from playwright.sync_api import sync_playwright

from robo.api import Api, carregar_env
from robo.portal import PORTAL


def main() -> None:
    carregar_env()
    api = Api()
    with sync_playwright() as pw:
        try:
            # usa o Google Chrome já instalado no computador (não precisa baixar o Chromium do Playwright)
            nav = pw.chromium.launch(headless=False, channel="chrome")
        except Exception:
            nav = pw.chromium.launch(headless=False)
        ctx = nav.new_context(viewport={"width": 1366, "height": 900}, locale="pt-BR", timezone_id="America/Sao_Paulo")
        page = ctx.new_page()
        page.goto(f"{PORTAL}/login")
        print("Faça o login na janela que abriu e escolha 'Portal do Parceiro'. Esperando até 10 minutos...")
        fim = time.time() + 600
        while time.time() < fim:
            page.wait_for_timeout(2000)
            if "/home" in page.url or "/performance" in page.url:
                break
        else:
            raise SystemExit("Não vi o Portal aberto em 10 minutos. Rode de novo.")
        page.wait_for_timeout(3000)
        api.salvar_sessao(json.dumps(ctx.storage_state()))
        nav.close()
    print("Pronto! Sessão enviada; o robô já pode rodar.")


if __name__ == "__main__":
    main()
