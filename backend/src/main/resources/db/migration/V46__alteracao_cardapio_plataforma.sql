-- Alteração de cardápio separada por plataforma: a do iFood e a da 99 são marcadas (e mostradas) à parte.
-- As marcações feitas até aqui no site eram do iFood (é o que o acompanhamento de novos mentorados usa).
ALTER TABLE painel_alteracao_cardapio ADD COLUMN IF NOT EXISTS plataforma VARCHAR(10) NOT NULL DEFAULT 'IFOOD';
ALTER TABLE painel_alteracao_cardapio DROP CONSTRAINT IF EXISTS painel_alteracao_cardapio_pkey;
ALTER TABLE painel_alteracao_cardapio ADD PRIMARY KEY (chave, semana, plataforma);
