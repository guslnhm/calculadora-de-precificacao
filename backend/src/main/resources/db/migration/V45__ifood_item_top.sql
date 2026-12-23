-- Top 5 itens mais vendidos de cada loja do iFood, lidos do Portal do Parceiro (Desempenho › Cardápio) pela tela.
-- O monitor de itens usa esta tabela para mandar o alerta de "item campeão pausado".
CREATE TABLE IF NOT EXISTS ifood_item_top (
    merchant_id    text          NOT NULL,
    posicao        int           NOT NULL,           -- 1 a 5
    nome           text          NOT NULL,           -- como aparece no Portal
    chave          text          NOT NULL,           -- nome sem acento, minúsculo, para casar com o cardápio
    quantidade     int,
    valor          numeric(14, 2),                   -- vendido no período (informado, ou quantidade × preço do cardápio)
    valor_estimado boolean       NOT NULL DEFAULT FALSE,
    valor_dia      numeric(14, 2),                   -- valor ÷ dias com venda no período
    participacao   numeric(7, 4),                    -- valor ÷ vendas de itens da loja no período (0 a 1)
    inicio         date          NOT NULL,
    fim            date          NOT NULL,
    fonte          text          NOT NULL DEFAULT 'PORTAL',
    lido_por       text,
    lido_em        timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, posicao)
);
CREATE INDEX IF NOT EXISTS ix_ifood_item_top_chave ON ifood_item_top (merchant_id, chave);
