"""Robô do Portal do iFood: pede as tarefas ao site, lê o funil de cada loja/período e devolve os números.

Roda no Railway (serviço com cron). Precisa de ROBO_API e ROBO_PORTAL_TOKEN. A sessão do Portal vem do site
(salva pelo login.py); se tiver expirado, avisa o site e para.
"""
from __future__ import annotations

import json
import os
import time
import traceback
from datetime import date
from itertools import groupby

from playwright.sync_api import sync_playwright

from robo.api import Api, carregar_env
from robo import portal

LIMITE_MINUTOS = int(os.environ.get("ROBO_LIMITE_MINUTOS", "50"))


def main() -> int:
    carregar_env()
    api = Api()
    estado = api.sessao()
    if not estado:
        print("Sem sessão do Portal: rode o login.py no seu computador.")
        exec_id = api.iniciar(0)
        api.finalizar(exec_id, "SESSAO_EXPIRADA", 0, 0, "Sem sessão salva: rode o login.py")
        return 2
    tarefas = api.tarefas()
    exec_id = api.iniciar(len(tarefas))
    print(f"{len(tarefas)} tarefas")
    ok = erros = 0
    falhas: list[str] = []
    situacao = "OK"
    inicio = time.monotonic()
    pendentes: list[dict] = []
    try:
        with sync_playwright() as pw:
            nav = pw.chromium.launch(headless=True)
            ctx = nav.new_context(storage_state=json.loads(estado), viewport={"width": 1366, "height": 900},
                                  locale="pt-BR", timezone_id="America/Sao_Paulo")
            page = ctx.new_page()
            portal.entrar(page)
            for chave, grupo in groupby(tarefas, key=lambda t: t["chave"]):
                grupo = list(grupo)
                if time.monotonic() - inicio > LIMITE_MINUTOS * 60:
                    situacao = "PARCIAL"
                    break
                try:
                    portal.trocar_loja(page, grupo[0]["nome"])
                except portal.SessaoExpirada:
                    raise
                except Exception as e:  # loja não achada etc.: segue para a próxima
                    erros += len(grupo)
                    falhas.append(f"{grupo[0]['nome']}: {e}")
                    continue
                for t in grupo:
                    try:
                        f = portal.funil(page, date.fromisoformat(t["de"]), date.fromisoformat(t["ate"]))
                        if f is None:
                            erros += 1
                            falhas.append(f"{t['nome']} {t['de']}: funil não encontrado")
                            continue
                        pendentes.append({"chave": chave, "tipo": t["tipo"], "de": t["de"], "ate": t["ate"],
                                          "visitas": f.visitas, "visualizacoes": f.visualizacoes, "sacola": f.sacola,
                                          "revisao": f.revisao, "concluidos": f.concluidos, "conversao": f.conversao})
                        ok += 1
                    except portal.SessaoExpirada:
                        raise
                    except Exception as e:
                        erros += 1
                        falhas.append(f"{t['nome']} {t['de']}: {e}")
                if len(pendentes) >= 20:
                    api.resultados(pendentes)
                    pendentes = []
            # a sessão renovada pelo navegador volta para o site (estende a validade)
            api.salvar_sessao(json.dumps(ctx.storage_state()))
            nav.close()
    except portal.SessaoExpirada:
        situacao = "SESSAO_EXPIRADA"
        falhas.insert(0, "O login do Portal expirou: rode o login.py de novo")
    except Exception as e:
        situacao = "ERRO"
        falhas.insert(0, f"{type(e).__name__}: {e}")
        traceback.print_exc()
    finally:
        try:
            api.resultados(pendentes)
        except Exception:
            traceback.print_exc()
        api.finalizar(exec_id, situacao, ok, erros, "\n".join(falhas[:30]) or None)
    print(f"{situacao}: {ok} lidas, {erros} com erro")
    return 0 if situacao in ("OK", "PARCIAL") else 1


if __name__ == "__main__":
    raise SystemExit(main())
