"""Leitura do funil "Conversão do cardápio" (Portal do iFood > Desempenho > Cardápio) a partir do texto da página.

O texto da página vem assim (um item por linha):
    Conversão do cardápio / ... / Visitas / 230 / visitaram seu cardápio / -28,31% abaixo / 100% /
    Visualizações / 180 / ... / Sacola / 70 / ... / Revisão / 65 / ... / Concluídos / 27 / concluíram o pedido /
    +1.300% acima / Conferir pedidos / 11,74% / e 9,1% o período anterior / Mais detalhes sobre este gráfico
"""
from __future__ import annotations

import re
from dataclasses import dataclass

ETAPAS = {
    "visitas": "Visitas",
    "visualizacoes": "Visualizações",
    "sacola": "Sacola",
    "revisao": "Revisão",
    "concluidos": "Concluídos",
}
_INTEIRO = re.compile(r"^\d{1,3}(\.\d{3})*$|^\d+$")
_PCT = re.compile(r"^(\d{1,3}(?:\.\d{3})*(?:,\d+)?)%$")


@dataclass
class Funil:
    visitas: int | None = None
    visualizacoes: int | None = None
    sacola: int | None = None
    revisao: int | None = None
    concluidos: int | None = None
    conversao: float | None = None  # fração (0.1176)

    def completo(self) -> bool:
        return self.visitas is not None and self.concluidos is not None


def _inteiro(s: str) -> int:
    return int(s.replace(".", ""))


def ler_funil(texto: str) -> Funil | None:
    """Extrai o funil do texto da página; None se o bloco não estiver lá."""
    linhas = [l.strip() for l in texto.splitlines() if l.strip()]
    try:
        ini = linhas.index("Conversão do cardápio")
    except ValueError:
        return None
    fim = len(linhas)
    for i in range(ini, len(linhas)):
        if linhas[i].startswith("Mais detalhes sobre este gráfico"):
            fim = i
            break
    bloco = linhas[ini:fim]
    f = Funil()
    for campo, rotulo in ETAPAS.items():
        for i, l in enumerate(bloco):
            if l == rotulo and i + 1 < len(bloco) and _INTEIRO.match(bloco[i + 1]):
                setattr(f, campo, _inteiro(bloco[i + 1]))
                break
    # conversão = o primeiro % depois de "Concluídos" que não seja variação (+x% acima / -x% abaixo)
    try:
        c = bloco.index("Concluídos")
        for l in bloco[c + 1:]:
            m = _PCT.match(l)
            if m:
                f.conversao = round(float(m.group(1).replace(".", "").replace(",", ".")) / 100, 4)
                break
    except ValueError:
        pass
    if f.conversao is None and f.completo() and f.visitas:
        f.conversao = round(f.concluidos / f.visitas, 4)
    return f if f.completo() else None


def periodo_aplicado(texto: str) -> str | None:
    """O período que a página mostra no rodapé dos filtros, ex.: "10/12 a 16/12"."""
    m = re.search(r"(\d{2}/\d{2}) a (\d{2}/\d{2})", texto)
    return f"{m.group(1)} a {m.group(2)}" if m else None
