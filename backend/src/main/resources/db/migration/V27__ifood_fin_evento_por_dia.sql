-- Os lançamentos do Financeiro (5,5 milhões de linhas, 3 GB) encheram o volume do Postgres. O sistema só lê as somas
-- por loja, dia e tipo; o detalhe de cada lançamento fica só para os últimos 45 dias (tela de conferência).
-- As tabelas nascem vazias: a compactação (FinanceiroCompactacao) preenche aos poucos, sem travar o deploy.

-- Lançamentos já contados (hash de loja + chave), para não somar duas vezes quando o mesmo período é buscado de novo.
CREATE TABLE IF NOT EXISTS ifood_fin_evento_visto (
    hash BIGINT PRIMARY KEY
);

-- Soma dos lançamentos por loja, dia (do pedido; sem pedido, início da apuração), tipo e período de apuração.
-- periodo_inicio sem valor fica 1900-01-01 (fora de qualquer consulta por período, como antes).
CREATE TABLE IF NOT EXISTS ifood_fin_evento_dia (
    merchant_id    VARCHAR(80)   NOT NULL,
    dia            DATE          NOT NULL,
    nome           VARCHAR(120)  NOT NULL,
    descricao      VARCHAR(300)  NOT NULL,
    impacto        BOOLEAN       NOT NULL,
    periodo_inicio DATE          NOT NULL,
    periodo_fim    DATE          NOT NULL,
    valor          NUMERIC(16,2) NOT NULL,
    qtd            INTEGER       NOT NULL,
    PRIMARY KEY (merchant_id, dia, nome, descricao, impacto, periodo_inicio, periodo_fim)
);

CREATE TABLE IF NOT EXISTS ifood_fin_estado (
    chave VARCHAR(40) PRIMARY KEY,
    valor VARCHAR(200)
);

DROP INDEX IF EXISTS ifood_fin_evento_periodo;
