-- Conversão e novos clientes da 99 (Portal 99Food), lançados à mão: a API financeira não traz esses números.
CREATE TABLE IF NOT EXISTS painel_manual_99 (
    chave          VARCHAR(80) NOT NULL,
    periodo_tipo   VARCHAR(10) NOT NULL,
    data_inicio    DATE        NOT NULL,
    conversao      NUMERIC(8,4),
    novos_clientes INTEGER,
    atualizado_em  TIMESTAMPTZ NOT NULL,
    atualizado_por VARCHAR(120),
    PRIMARY KEY (chave, periodo_tipo, data_inicio)
);
