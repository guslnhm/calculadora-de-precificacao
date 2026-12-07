# RIZQ · Gestão de Delivery

Plataforma web full stack que uso no dia a dia da **RIZQ Consultoria** para acompanhar, precificar e operar cerca de **120 restaurantes** no iFood e na 99Food.

O projeto começou em julho de 2026 como uma calculadora de precificação e foi crescendo conforme a rotina da consultoria pedia. Hoje ele faz quatro coisas:

- **coleta dados** de 4 APIs do iFood e da API da 99Food todos os dias;
- **consolida** pedidos, faturamento, repasse e custos de cada loja;
- **avisa pelo WhatsApp** quando uma loja fecha fora do horário;
- **entrega a cada dono de restaurante**, toda segunda de manhã, um boletim com os números da semana.

![Boletim semanal de uma loja (tema escuro)](docs/capturas/boletim-escuro.png)

> Todas as capturas usam **lojas e números fictícios**. O sistema roda com dados reais de clientes, que não aparecem neste repositório.

---

## Em números

| | |
|---|---|
| Lojas acompanhadas | ~120 (117 iFood · 2 na 99Food) |
| Volume monitorado | ~15 mil pedidos e ~R$ 840 mil em vendas **por semana** |
| Usuários | equipe da consultoria + mentorados (donos de restaurante), em fase piloto com 3 mentorados |
| Rotinas automáticas | 8 (de 30 em 30 segundos até semanais) |
| Código | ~22 mil linhas de Java · ~16 mil de React · 25 migrações de banco · 167 testes automatizados |

---

## O problema

Um restaurante no delivery paga comissão, taxa de transação, mensalidade, antecipação, cupons e promoções. No fim do mês, quase nenhum dono sabe responder **quanto de cada venda realmente ficou com ele**. A consultoria montava isso à mão: exportava relatórios do Portal do iFood, colava em planilhas, juntava com o Power BI e digitava o repasse de cada loja, toda semana.

Este sistema automatizou esse trabalho e acrescentou o que a planilha não fazia: alerta em tempo real de loja fechada, estimativa de quanto se perdeu com isso e alteração de preços direto no cardápio do iFood.

---

## Funcionalidades

### 1. Painel da carteira
Todas as lojas numa tabela: faturamento, pedidos, ticket médio, cancelamentos, repasse, tempo fechada e a venda estimada perdida, com a variação contra a semana anterior e os destaques de maiores altas e quedas.

![Carteira de lojas](docs/capturas/carteira.png)

### 2. Boletim semanal da loja
Indicadores com comparação ao período anterior, evolução das últimas 12 semanas, vendas por dia da semana, % de cancelamento, conversão, ticket médio e o histórico de fechamentos. Funciona no celular como aplicativo (PWA), em tema claro ou escuro.

![Boletim no celular](docs/capturas/celular.png)

### 3. Custos fixos × variáveis
Para onde foi cada real vendido, a partir dos lançamentos oficiais do **módulo Financeiro do iFood**:
- **custos fixos:** comissão, taxa de transação e mensalidade, que a loja não escolhe;
- **custos variáveis:** promoções e cupons, que a loja escolhe bancar;
- **fica com a loja:** o que sobra.

A conta fecha centavo a centavo com o repasse: `vendas − fixos − variáveis + ajustes = fica com a loja`.

![Custos fixos × variáveis](docs/capturas/custos.png)

### 4. Calculadora de precificação
Preço de venda a partir do CMV, do frete, dos impostos, das taxas da plataforma e da margem desejada. Mostra o preço com cada faixa de cupom do iFood e indica se ele cai dentro da faixa. Há versões para a 99Food e uma calculadora reversa, que mostra a margem real de um preço já definido.

![Calculadora de precificação](docs/capturas/simulacao.png)

### 5. Operação no iFood pelo site
- **Cardápio ao vivo:** troca de preço e pausa de itens, com histórico de quem alterou e botão de desfazer.
- **Reajuste em lote:** liga cada item do iFood ao item da calculadora e publica todos os preços novos de uma vez, com prévia, barra de progresso e "desfazer tudo".
- **Monitores:**
  - de lojas, a cada 30 segundos: abre um incidente e avisa o grupo de WhatsApp da loja;
  - de itens pausados, que o iFood não notifica.
- **Resumo diário** por WhatsApp e **acesso externo**, com chave própria para BIs de parceiros.

---

## Login e acesso

![Tela de login](docs/capturas/login.png)

Há dois perfis:
- **Equipe:** vê todas as lojas e todas as ferramentas.
- **Mentorado:** o dono do restaurante, que vê **só as próprias lojas** e só o painel. A regra é aplicada no backend, num filtro que confere cada requisição, e não apenas escondendo telas.

Como a autenticação funciona:
- **Cadastro por convite:** a equipe gera um link que expira, com as lojas já definidas, e o mentorado cria a própria senha.
- **Senhas:** guardadas com **BCrypt**.
- **Sessão:** o token é aleatório, e o banco guarda só o **hash SHA-256** dele. A sessão vale 30 dias desde o último uso e sobrevive a um novo deploy.
- **Proteção contra tentativa e erro:** 5 senhas erradas seguidas bloqueiam o e-mail por 10 minutos.
- **Troca de senha:** por link de uso único.
- **Painel de adesão:** mostra quem entrou nos últimos 7 e 30 dias e quem nunca acessou.

---

## Arquitetura

```mermaid
flowchart LR
    U["Equipe e mentorados"] --> FE["Frontend React (Vercel)"]
    FE -->|"REST + token"| BE["Backend Spring Boot (Railway)"]
    BE --> DB[("PostgreSQL")]
    BE --> BI[("Base histórica do BI")]
    BE --> IF["APIs iFood: Merchant, Catalog, Analytics, Financial"]
    BE --> N9["99Food Open Platform"]
    BE --> WA["WhatsApp: Evolution API ou Z-API"]
```

| Camada | Tecnologias |
|---|---|
| Backend | Java 17, Spring Boot 3.5, JDBC/JPA, Flyway, JUnit |
| Frontend | React 19, Vite, React Router, gráficos em SVG próprio, PWA |
| Dados | PostgreSQL (operacional) + PostgreSQL da base histórica (BI) |
| Infra | Railway (API e banco), Vercel (site), Docker Compose (local), GitHub Actions (CI e backup) |

### Rotinas automáticas (horário de Brasília)

| Quando | O quê |
|---|---|
| a cada 30 s | monitor de lojas abertas ou fechadas |
| a cada 10 min | monitor de itens pausados |
| 07:15 | coleta do Financeiro iFood; reconfere 15 dias, ou 45 às segundas |
| 09:40 | coleta do Analytics iFood (dia anterior) |
| 10:00–13:40, a cada 20 min | relê o dia anterior até os números pararem de mudar e envia o resumo diário |
| 11:10 | coleta do financeiro da 99Food |
| segunda 10:30 | reimportação do histórico do BI antigo |
| domingo 04:30 | limpeza do Financeiro (mantém 13 meses) |

---

## Desafios técnicos e o que aprendi

- **Homologação no iFood.** O módulo Financeiro exige um app próprio, homologado pelo iFood. Passei pelo processo formal: vídeos de cada fluxo, formulário técnico sobre conciliação e logs de chamadas. O app foi aprovado e hoje está autorizado por mais de 120 lojas.
- **Limites das APIs.** A API de vendas aceita no máximo 8 dias por consulta e devolve 20 itens por página; a de lançamentos, até 100. A coleta divide o período em janelas, pagina e reconfere os dias recentes, porque a plataforma lança ajustes atrasados.
- **Um incidente em produção.** A primeira carga completa guardava o JSON bruto de cada lançamento e lotou o volume de 500 MB do banco, que caiu. Corrigi em três frentes:
  - deixei de guardar o JSON, numa migração;
  - criei uma retenção automática de 13 meses;
  - passei a estimar o tamanho de cada carga antes de rodar.

  A lição foi medir antes de carregar dados em volume.
- **Conexões travadas.** Depois de uma sequência de chamadas, as conexões HTTP/2 com a API ficavam presas e as requisições esgotavam o tempo. Forçar HTTP/1.1 no cliente resolveu.
- **Dados que chegam aos poucos.** O iFood libera o dia anterior de forma gradual depois das 9h. Em vez de confiar na primeira leitura, o sistema relê o dia até os números se estabilizarem e só então envia o resumo.
- **Conferência dos números.** Validei os valores da API contra os relatórios do Portal do Parceiro, loja por loja, até bater centavo a centavo. Cada diferença virou uma regra documentada, como o fuso horário das datas, a data de apuração das ocorrências e quem paga cada tipo de promoção.
- **Venda perdida com a loja fechada.** Cada hora de loja fechada é multiplicada pela venda média daquela loja, naquele dia da semana e naquela hora.

---

## Rodando localmente

**Requisitos:** Docker e Docker Compose. Para desenvolver sem Docker: Java 17, Maven e Node 20 ou mais novo.

1. Crie um `.env` na raiz com as variáveis do banco (`POSTGRES_*` e `SPRING_DATASOURCE_*`). O arquivo `backend/src/main/resources/application-example.yaml` serve de referência.
2. Suba tudo:
   ```bash
   docker compose up -d --build
   ```
   - Site: http://localhost:3000
   - API: http://localhost:8080

As integrações ficam desligadas até que existam credenciais:
- iFood: `IFOOD_*` e `IFOOD_FIN_*`;
- 99Food: `FOOD99_*`;
- WhatsApp: `WHATSAPP_PROVIDER`, `EVOLUTION_*` e `ZAPI_*`;
- monitores e coletas: `MONITOR_ATIVO`, `PAINEL_COLETA_ATIVA` e similares.

Em produção, as credenciais ficam só nas variáveis do Railway.

**Testes:**
```bash
cd backend && ./mvnw test
cd frontend && npm ci && npm run lint && npm run build
```

O GitHub Actions roda os testes do backend e o build do frontend em cada pull request.

---

## Autor

[@guslnhm](https://github.com/guslnhm)

Projeto desenvolvido e mantido por mim. Ele cobre a modelagem dos dados, as integrações com APIs, o backend, o frontend, o deploy e a operação em produção.

---

## Aviso de uso

Este repositório está disponível publicamente para fins educacionais e de portfólio profissional.

Não é permitido reutilizar comercialmente, redistribuir ou implantar este projeto sem autorização explícita.

*This repository is publicly available for portfolio and educational purposes. Commercial reuse, redistribution or deployment without explicit authorization is not permitted.*
