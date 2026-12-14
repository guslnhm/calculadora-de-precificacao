-- Cancelamentos por dia, origem e motivo (Analytics do iFood): base do critério de cancelamento do Super.
CREATE TABLE IF NOT EXISTS painel_cancelamento (
    merchant_id VARCHAR(64)  NOT NULL,
    dia         DATE         NOT NULL,
    origem      VARCHAR(40)  NOT NULL,
    codigo      VARCHAR(20)  NOT NULL,
    motivo      VARCHAR(300) NOT NULL,
    quantidade  INT          NOT NULL,
    PRIMARY KEY (merchant_id, dia, origem, codigo, motivo)
);
CREATE INDEX IF NOT EXISTS painel_cancelamento_dia ON painel_cancelamento (dia);
