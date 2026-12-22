"""Navegação no Portal do Parceiro do iFood com Playwright, só pela tela (sem a API interna do Portal)."""
from __future__ import annotations

import time
from datetime import date

from playwright.sync_api import Page, TimeoutError as PwTimeout

from .funil import Funil, ler_funil, periodo_aplicado

PORTAL = "https://portal.ifood.com.br"


class SessaoExpirada(Exception):
    pass


def fechar_avisos(page: Page) -> None:
    """Fecha pop-ups informativos do Portal (ex.: avisos do iFood Hits) que cobrem a tela."""
    for _ in range(3):
        fechou = False
        for nome in ("Fechar", "Fechar notificação"):
            botao = page.get_by_role("button", name=nome, exact=True)
            try:
                if botao.count() and botao.first.is_visible():
                    botao.first.click(timeout=2000)
                    fechou = True
            except PwTimeout:
                pass
        page.keyboard.press("Escape")
        if not fechou:
            return
        time.sleep(0.5)


def entrar(page: Page) -> None:
    """Abre o Portal do Parceiro; erro SessaoExpirada se cair na tela de login."""
    page.goto(f"{PORTAL}/home", wait_until="domcontentloaded")
    page.wait_for_timeout(4000)
    if "/login" in page.url or "/logout" in page.url:
        raise SessaoExpirada()
    if "/chains" in page.url:  # "O que você deseja acessar?" -> Portal do Parceiro
        page.get_by_text("Portal do Parceiro", exact=True).last.click()
        page.wait_for_timeout(4000)
    if "/login" in page.url:
        raise SessaoExpirada()
    fechar_avisos(page)


def trocar_loja(page: Page, nome: str) -> None:
    """Escolhe a loja pelo nome exato no seletor de lojas do Portal."""
    page.goto(f"{PORTAL}/home", wait_until="domcontentloaded")
    page.wait_for_timeout(3000)
    if "/login" in page.url:
        raise SessaoExpirada()
    busca = page.get_by_role("combobox", name="Busque pelo nome ou ID")
    if not busca.count() or not busca.first.is_visible():
        fechar_avisos(page)
        # o seletor fica no topo: o botão com o nome da loja atual (o primeiro botão com texto no topo da página,
        # tirando "Ajuda" e "Ecossistema") abre a lista de lojas
        abriu = False
        for b in page.get_by_role("button").all()[:15]:
            try:
                txt = (b.inner_text(timeout=500) or "").strip()
                caixa = b.bounding_box()
            except PwTimeout:
                continue
            if caixa and caixa["y"] < 80 and len(txt) > 3 and txt not in ("Ajuda", "Ecossistema"):
                b.click()
                abriu = True
                break
        if not abriu:
            raise RuntimeError("não achei o seletor de lojas no topo do Portal")
        busca.first.wait_for(timeout=10000)
    busca.first.click()
    busca.first.fill("")
    busca.first.type(nome[:40], delay=30)
    page.wait_for_timeout(2500)
    alvo = page.get_by_text(nome, exact=True)
    if not alvo.count():
        raise LookupError(f"loja não encontrada no Portal: {nome}")
    alvo.last.click()
    page.wait_for_timeout(4000)
    fechar_avisos(page)


def _digitar_data(page: Page, campo, valor: date) -> None:
    campo.click()
    page.keyboard.press("Control+A")
    campo.type(valor.strftime("%d/%m/%Y"), delay=40)
    page.wait_for_timeout(300)


def funil(page: Page, de: date, ate: date) -> Funil | None:
    """Lê o funil de conversão do cardápio da loja aberta, no período de/ate."""
    page.goto(f"{PORTAL}/performance-v2/catalog", wait_until="domcontentloaded")
    page.get_by_role("button", name="Filtros").first.wait_for(timeout=30000)
    page.wait_for_timeout(1500)
    fechar_avisos(page)
    page.get_by_role("button", name="Filtros").first.click()
    page.get_by_text("Personalizado", exact=True).first.click()
    campos = page.get_by_placeholder("dd/MM/yyyy")
    campos.first.wait_for(timeout=10000)
    _digitar_data(page, campos.nth(0), de)
    _digitar_data(page, campos.nth(1), ate)
    page.get_by_role("button", name="Aplicar").first.click()
    esperado = f"{de:%d/%m} a {ate:%d/%m}"
    for _ in range(20):
        page.wait_for_timeout(1000)
        texto = page.inner_text("body")
        if periodo_aplicado(texto) == esperado and "Conversão do cardápio" in texto:
            page.wait_for_timeout(1500)  # deixa os números do período novo carregarem
            return ler_funil(page.inner_text("body"))
    raise RuntimeError(f"o Portal não aplicou o período {esperado}")
