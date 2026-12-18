-- Loja com várias unidades: o custo (CMV) é da loja, o preço é de cada unidade.
-- A unidade principal continua guardando o preço em itens.preco_venda_atual_ifood (é o que as outras telas usam);
-- aqui ficam os preços das outras unidades, que mudam só quando alguém aperta Atualizar.
CREATE TABLE IF NOT EXISTS item_preco_unidade (
    item_id       BIGINT        NOT NULL REFERENCES itens (id) ON DELETE CASCADE,
    merchant_id   VARCHAR(80)   NOT NULL,
    preco         NUMERIC(12, 2) NOT NULL,
    atualizado_em TIMESTAMPTZ   NOT NULL DEFAULT now(),
    PRIMARY KEY (item_id, merchant_id)
);
