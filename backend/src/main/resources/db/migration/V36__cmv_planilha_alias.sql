-- Associações confirmadas na planilha de custos: o nome como veio na planilha → item da loja.
-- Na próxima planilha, o mesmo nome cai direto no item certo.
CREATE TABLE IF NOT EXISTS item_planilha_alias (
    loja_id   BIGINT       NOT NULL,
    nome      VARCHAR(200) NOT NULL,   -- nome normalizado (NomesParecidos.normalizar)
    item_id   BIGINT       NOT NULL REFERENCES itens (id) ON DELETE CASCADE,
    criado_em TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (loja_id, nome)
);
