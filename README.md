# RIZQ · Gestão de Delivery

Plataforma web da **RIZQ Consultoria** para acompanhar, precificar e operar restaurantes no **iFood** e na **99Food**.

O projeto nasceu como uma calculadora de precificação. Hoje é o sistema de trabalho da consultoria: a equipe acompanha a carteira de lojas, cuida do cardápio direto no iFood, recebe alertas de loja fechada pelo WhatsApp e mostra a cada mentorado, toda segunda-feira, como foi a semana da loja, com os números financeiros vindos das próprias plataformas.

> O repositório é público para fins de portfólio. Veja o [aviso de uso](#aviso-de-uso) no final.

---

## O que o sistema faz

### Painel e boletim semanal
- **Carteira:** todas as lojas numa tabela, com pedidos, faturamento, ticket médio, cancelamentos, novos clientes, repasse e a variação contra a semana anterior.
- **Boletim da loja:** uma página por loja e por período (semana ou mês), com:
  - gráficos de evolução e de vendas por dia da semana;
  - % de cancelamento;
  - tempo de entrega;
  - tempo de loja fechada e a venda estimada perdida nesse tempo.
- **Custos fixos × variáveis:** mostra, a partir do valor dos itens, quanto vai para a plataforma (comissão, taxas, mensalidade), quanto vai para promoções da loja e quanto **fica com a loja**.
- **Base histórica:** importa o histórico do antigo Power BI e recebe o relatório de pedidos do Portal do Parceiro.
- **Acesso do mentorado:** cada mentorado vê só as próprias lojas.

### Financeiro automático
- **iFood – módulo Financial:** app próprio, homologado pelo iFood, que coleta todo dia, por loja:
  - lançamentos financeiros;
  - repasses e antecipações;
  - vendas.

  O repasse e o valor bruto do boletim vêm direto da API, sem digitação manual. Ajustes que chegam atrasados são reconferidos: 15 dias para trás nos dias de semana e 45 dias às segundas.
- **99Food:** coleta dos lançamentos por pedido (Open Platform).
- **Conciliação:** arquivo de conciliação por loja e competência, e exportação em CSV.

### Cardápio e preços
- **Calculadora de precificação:** preço ideal a partir do CMV, das taxas da plataforma, do frete, dos cupons e da margem desejada, com versões para iFood e 99Food.
- **Calculadora reversa:** a margem real de quem já tem o preço definido.
- **Cardápio ao vivo:** leitura do cardápio do iFood, troca de preço e pausa de itens pelo site, com histórico de quem alterou e opção de desfazer.
- **Reajuste geral:**
  - a calculadora define o preço novo;
  - cada item do iFood é ligado ao item da calculadora;
  - os preços são publicados em lote, com prévia, progresso e "desfazer tudo".

### Operação
- **Monitor de lojas:** a cada 30 segundos, confere se cada loja está aberta. Quando uma loja fecha ou é pausada fora do horário, abre um incidente e avisa o grupo de WhatsApp da loja.
- **Monitor de itens:** avisa quando um item do cardápio é pausado (o iFood não notifica isso).
- **Resumo diário:** todo dia, um resumo do dia anterior por grupo, com pedidos, faturamento, cancelamentos e fechamentos.
- **Loja no iFood:** informações, pausas e horário de funcionamento direto na API Merchant.
- **Acessos externos:** chave própria para BIs de parceiros lerem os números diários só das lojas liberadas.

---

## Arquitetura

```mermaid
flowchart LR
    U[Equipe e mentorados] --> FE[Frontend React<br/>Vercel]
    FE -->|REST + token| BE[Backend Spring Boot<br/>Railway]
    BE --> DB[(PostgreSQL<br/>Railway)]
    BE --> BI[(Base histórica<br/>"pedidos")]
    BE --> IF[APIs iFood<br/>Merchant · Catalog · Analytics · Financial]
    BE --> N9[99Food<br/>Open Platform]
    BE --> WA[WhatsApp<br/>Evolution API / Z-API]
```

```text
frontend/   React 19 + Vite (PWA instalável, tema claro/escuro)
backend/    Spring Boot 3.5 · Java 17 · migrações Flyway (backend/src/main/resources/db/migration)
.github/    CI (testes do backend + build do frontend) e backup manual do PostgreSQL
```

### Rotinas automáticas (horário de Brasília)

| Quando | O quê |
|---|---|
| a cada 30 s | monitor de lojas abertas ou fechadas |
| a cada 10 min | monitor de itens pausados |
| 07:15 diário | coleta do Financeiro iFood |
| 09:40 diário | coleta do Analytics iFood (dia anterior) |
| 10:00–13:40, a cada 20 min | releitura do dia anterior até os números fecharem, e resumo diário |
| 11:10 diário | coleta do financeiro da 99Food |
| segunda 10:30 | reimportação do histórico do BI antigo |
| domingo 04:30 | limpeza do Financeiro iFood (mantém 13 meses) |

---

## Rodando localmente

**Requisitos:** Docker e Docker Compose. Para desenvolver sem Docker: Java 17, Maven e Node 20 ou mais novo.

1. Copie `backend/src/main/resources/application-example.yaml` e crie um `.env` na raiz com as variáveis do banco: `POSTGRES_*` e `SPRING_DATASOURCE_*`.
2. Suba tudo com:
   ```bash
   docker compose up -d --build
   ```
   - Frontend: http://localhost:3000
   - API: http://localhost:8080

As integrações ficam desligadas até as credenciais existirem, e cada uma é ligada pela sua própria variável:

| Integração | Variáveis |
|---|---|
| iFood | `IFOOD_*` e `IFOOD_FIN_*` |
| 99Food | `FOOD99_*` |
| WhatsApp | `WHATSAPP_PROVIDER`, `EVOLUTION_*` e `ZAPI_*` |
| Monitores e coletas | `MONITOR_ATIVO`, `MONITOR_ITENS_ATIVO`, `PAINEL_COLETA_ATIVA` e `FOOD99_COLETA_ATIVA` |

Em produção, as credenciais ficam só nas variáveis do Railway, nunca no repositório.

**Testes:**
```bash
cd backend && ./mvnw test
cd frontend && npm ci && npm run lint && npm run build
```

---

## Aviso de uso

Este repositório está disponível publicamente para fins educacionais e de portfólio profissional.

Não é permitido reutilizar comercialmente, redistribuir ou implantar este projeto sem autorização explícita.

*This repository is publicly available for portfolio and educational purposes. Commercial reuse, redistribution or deployment without explicit authorization is not permitted.*
