-- Loja da 99 <-> loja do painel (chave do painel: merchant do iFood, "bi:<id_operacao>" ou "99:<shop_id>" quando só existe na 99)
CREATE TABLE IF NOT EXISTS food99_vinculo (
    shop_id       VARCHAR(32)  PRIMARY KEY,
    chave         VARCHAR(80)  NOT NULL,
    metodo        VARCHAR(10)  NOT NULL,     -- NOME, MANUAL, NENHUM
    atualizado_em TIMESTAMPTZ  NOT NULL
);

-- Desde quando a API da 99 cobre a loja: antes disso o painel usa os números da 99 que estão no BI
ALTER TABLE food99_loja ADD COLUMN IF NOT EXISTS historico_desde DATE;
-- as lojas vinculadas em 30/11/2026 foram coletadas de 01/09/2026 em diante
UPDATE food99_loja SET historico_desde = DATE '2026-09-01' WHERE ultima_coleta IS NOT NULL AND historico_desde IS NULL;
