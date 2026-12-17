-- CMV 0 = item ainda sem custo: não é um valor de verdade, então não fica no histórico.
-- (A V35 original copiou também os itens com CMV 0 como "cadastro".)
DELETE FROM item_cmv_historico WHERE fonte = 'CADASTRO' AND (cmv IS NULL OR cmv = 0);
