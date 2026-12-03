-- Módulo Financial do iFood (Sales, Financial Events, Settlements, Anticipation e arquivo de conciliação).

CREATE TABLE IF NOT EXISTS ifood_fin_venda (
    merchant_id      VARCHAR(80)  NOT NULL,
    sale_id          VARCHAR(80)  NOT NULL,
    short_id         VARCHAR(20),
    criado_em        TIMESTAMPTZ,
    dia              DATE,
    status           VARCHAR(30),
    canal            VARCHAR(30),
    tipo_entrega     VARCHAR(60),
    itens            NUMERIC(12,2),
    taxa_entrega     NUMERIC(12,2),
    taxa_servico     NUMERIC(12,2),
    beneficio_ifood  NUMERIC(12,2),
    beneficio_loja   NUMERIC(12,2),
    beneficio_outros NUMERIC(12,2),
    comissao         NUMERIC(12,2),
    taxa_pagamento   NUMERIC(12,2),
    outros           NUMERIC(12,2),
    saldo            NUMERIC(12,2),
    pagamento        VARCHAR(120),
    responsavel      VARCHAR(60),
    repasse_previsto DATE,
    json             TEXT,
    atualizado_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, sale_id)
);
CREATE INDEX IF NOT EXISTS ifood_fin_venda_dia ON ifood_fin_venda (merchant_id, dia);

CREATE TABLE IF NOT EXISTS ifood_fin_evento (
    merchant_id    VARCHAR(80)  NOT NULL,
    chave          VARCHAR(64)  NOT NULL,
    nome           VARCHAR(120),
    descricao      VARCHAR(300),
    gatilho        VARCHAR(80),
    competencia    VARCHAR(7),
    periodo_inicio DATE,
    periodo_fim    DATE,
    ref_tipo       VARCHAR(30),
    ref_id         VARCHAR(80),
    ref_data       TIMESTAMPTZ,
    impacto        BOOLEAN,
    valor          NUMERIC(12,2),
    base_calculo   NUMERIC(12,2),
    repasse_previsto DATE,
    pagamento      VARCHAR(60),
    responsavel    VARCHAR(60),
    json           TEXT,
    atualizado_em  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, chave)
);
CREATE INDEX IF NOT EXISTS ifood_fin_evento_periodo ON ifood_fin_evento (merchant_id, periodo_inicio);

CREATE TABLE IF NOT EXISTS ifood_fin_repasse (
    merchant_id      VARCHAR(80)  NOT NULL,
    item_id          VARCHAR(80)  NOT NULL,
    apuracao_inicio  DATE         NOT NULL,
    apuracao_fim     DATE,
    tipo             VARCHAR(40),
    valor            NUMERIC(12,2),
    status           VARCHAR(30),
    data_pagamento   DATE,
    transacao        VARCHAR(80),
    banco            TEXT,
    origens          TEXT,
    atualizado_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, item_id, apuracao_inicio)
);

CREATE TABLE IF NOT EXISTS ifood_fin_antecipacao (
    merchant_id      VARCHAR(80)  NOT NULL,
    chave            VARCHAR(64)  NOT NULL,
    apuracao_inicio  DATE,
    apuracao_fim     DATE,
    tipo             VARCHAR(30),
    status           VARCHAR(30),
    valor_original   NUMERIC(12,2),
    valor_antecipado NUMERIC(12,2),
    taxa_valor       NUMERIC(12,2),
    taxa_percentual  NUMERIC(8,4),
    data_original    DATE,
    data_antecipada  DATE,
    json             TEXT,
    atualizado_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, chave)
);

-- Arquivo mensal de conciliação (pedido sob demanda; guardado aqui para download).
CREATE TABLE IF NOT EXISTS ifood_fin_conciliacao (
    merchant_id   VARCHAR(80) NOT NULL,
    competencia   VARCHAR(7)  NOT NULL,
    request_id    VARCHAR(80),
    status        VARCHAR(20) NOT NULL,
    pedido_em     TIMESTAMPTZ NOT NULL DEFAULT now(),
    pronto_em     TIMESTAMPTZ,
    erro          TEXT,
    arquivo_gz    BYTEA,
    linhas        INTEGER,
    total_impacto NUMERIC(14,2),
    PRIMARY KEY (merchant_id, competencia)
);

CREATE TABLE IF NOT EXISTS ifood_fin_coleta (
    merchant_id   VARCHAR(80) PRIMARY KEY,
    nome          VARCHAR(200),
    ultima_coleta TIMESTAMPTZ,
    de            DATE,
    ate           DATE,
    erro          TEXT
);
