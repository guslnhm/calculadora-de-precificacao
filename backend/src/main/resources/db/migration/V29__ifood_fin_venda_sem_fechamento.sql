-- Vendas concluídas buscadas antes do fechamento (sem forma de pagamento e sem repasse previsto) ficaram com saldo 0
-- provisório. Viram vazias, para a coleta diária buscá-las de novo até virem completas.
UPDATE ifood_fin_venda
SET itens = NULL, taxa_entrega = NULL, taxa_servico = NULL, saldo = NULL
WHERE status <> 'CANCELLED' AND COALESCE(pagamento, '') = '' AND repasse_previsto IS NULL;
