-- Super do iFood pela API Sales: se a venda conta como cancelamento ou chamado (classificada no Java, SuperVenda).
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS super_cancelamento BOOLEAN;
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS super_chamado BOOLEAN;
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS super_codigo VARCHAR(10);
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS super_entregue BOOLEAN;
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS super_valor NUMERIC(12, 2);
-- versão da regra que classificou (NULL = ainda não classificada)
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS super_versao SMALLINT;
CREATE INDEX IF NOT EXISTS ifood_fin_venda_super ON ifood_fin_venda (merchant_id, dia)
    WHERE super_cancelamento OR super_chamado;
