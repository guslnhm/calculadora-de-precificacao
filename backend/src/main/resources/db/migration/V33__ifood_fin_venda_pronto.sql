-- Pedido marcado como pronto pela loja (evento READY_TO_DELIVER da API Sales). NULL = venda ainda sem o dado
-- (o histórico é preenchido em segundo plano, a partir do json guardado).
ALTER TABLE ifood_fin_venda ADD COLUMN IF NOT EXISTS pronto BOOLEAN;
-- vendas que ainda faltam preencher (o índice esvazia à medida que o preenchimento anda)
CREATE INDEX IF NOT EXISTS ifood_fin_venda_pronto_pendente ON ifood_fin_venda (dia)
    WHERE pronto IS NULL AND json IS NOT NULL;
