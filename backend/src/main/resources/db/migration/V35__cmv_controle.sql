-- Controle de CMV: item que a loja não vende mais (sai da lista, o histórico fica) e o histórico de cada CMV.
ALTER TABLE itens ADD COLUMN IF NOT EXISTS comercializado BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE IF NOT EXISTS item_cmv_historico (
    id        BIGSERIAL PRIMARY KEY,
    item_id   BIGINT        NOT NULL REFERENCES itens (id) ON DELETE CASCADE,
    cmv       NUMERIC(12, 2),
    anterior  NUMERIC(12, 2),
    fonte     VARCHAR(20)   NOT NULL,   -- CADASTRO | MANUAL | PLANILHA | IMPORTACAO
    usuario   VARCHAR(150),
    criado_em TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_item_cmv_historico_item ON item_cmv_historico (item_id, criado_em);

-- ponto de partida: o CMV de hoje de cada item, na data do cadastro
INSERT INTO item_cmv_historico (item_id, cmv, anterior, fonte, usuario, criado_em)
SELECT i.id, i.cmv, NULL, 'CADASTRO', NULL, COALESCE(i.criado_em, now())
FROM itens i
WHERE i.cmv IS NOT NULL AND i.cmv > 0   -- 0 = ainda sem custo
  AND NOT EXISTS (SELECT 1 FROM item_cmv_historico h WHERE h.item_id = i.id);
