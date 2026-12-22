# Robô do Portal do iFood

Lê, pela tela do Portal do Parceiro (Desempenho → Cardápio → **Conversão do cardápio**), o funil de cada loja
(visitas, visualizações, sacola, revisão, concluídos e conversão) e preenche no site o que estiver faltando:

- conversão **semanal** (seg–dom, últimas 6 semanas) e **mensal** (últimos 2 meses) em *Valores do Portal*;
- visitas e conversão das **semanas dos novos mentorados** (janelas de 7 dias a partir do dia da alteração).

Nunca sobrescreve um valor lançado à mão. Não usa a API interna do Portal: só lê a página, como uma pessoa.

Feito com **Playwright (Python)**.

## Como funciona

1. `login.py` roda no **seu computador**: abre o Portal, você entra normalmente, e a sessão do navegador vai
   para o site **criptografada** (AES-GCM, chave em `ROBO_PORTAL_CHAVE`). A senha não passa pelo robô.
2. `coletar.py` roda no **Railway** (serviço com cron): pega a sessão, pede ao site a lista do que falta
   (`/robo-portal/tarefas`), lê cada loja e período no Portal e devolve (`/robo-portal/resultados`).
   No fim, guarda a sessão renovada. Se o login tiver expirado, marca a sessão como expirada e o site mostra o
   aviso em **Painel → Dados e coleta**.

Cada execução tem limite de 50 min (`ROBO_LIMITE_MINUTOS`); o que sobrar fica para a próxima.

## Configuração (uma vez)

**Variáveis do serviço do backend no Railway**

- `ROBO_PORTAL_TOKEN`: um segredo longo (≥ 24 caracteres). Gere com `python -c "import secrets; print(secrets.token_urlsafe(32))"`.
- `ROBO_PORTAL_CHAVE`: chave de 32 bytes em base64. Gere com `python -c "import os,base64; print(base64.b64encode(os.urandom(32)).decode())"`.

**Serviço novo no Railway (o robô)**

- *New → GitHub Repo* → este repositório, **Root Directory** `robo-portal` (usa o `Dockerfile`).
- Variáveis: `ROBO_API` (endereço do backend) e `ROBO_PORTAL_TOKEN` (o mesmo do backend).
- *Settings → Cron Schedule*: por exemplo `0 9,15,21 * * *` (UTC = 6h, 12h e 18h em Brasília).

**No seu computador (para o login)**

```bash
cd robo-portal
python -m venv .venv && source .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install -r requirements.txt
# só se você NÃO tiver o Google Chrome instalado (baixa ~150 MB):
# python -m playwright install chromium
cp env.exemplo .env    # preencha ROBO_PORTAL_TOKEN
python login.py
```

Quando o site avisar que o login expirou, rode só `python login.py` de novo.

## Testes

```bash
pip install -r requirements-dev.txt
pytest
```
