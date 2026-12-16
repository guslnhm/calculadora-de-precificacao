-- Unidade principal de cada loja da calculadora (rede com várias unidades): é dela o preço do iFood
-- que vale nos itens. As outras unidades só avisam quando o preço delas for diferente.
ALTER TABLE loja_ifood ADD COLUMN IF NOT EXISTS principal BOOLEAN NOT NULL DEFAULT FALSE;
