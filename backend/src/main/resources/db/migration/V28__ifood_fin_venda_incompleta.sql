-- Vendas buscadas antes de a API Sales ter os valores ficaram com tudo zerado (sem pagamento nem repasse previsto).
-- Viram vazias, para a coleta diária buscá-las de novo até virem completas.
UPDATE ifood_fin_venda
SET itens = NULL, taxa_entrega = NULL, taxa_servico = NULL, saldo = NULL
WHERE COALESCE(itens, 0) = 0 AND COALESCE(saldo, 0) = 0 AND COALESCE(taxa_entrega, 0) = 0
  AND repasse_previsto IS NULL AND COALESCE(pagamento, '') = '';
