-- Clientes (donos) e as lojas de cada um, para somar e filtrar no painel. Cada loja do painel pertence a um cliente só.
CREATE TABLE IF NOT EXISTS painel_cliente (
    id        SERIAL PRIMARY KEY,
    nome      VARCHAR(120) NOT NULL UNIQUE,
    criado_em TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS painel_cliente_loja (
    chave      VARCHAR(80) PRIMARY KEY,
    cliente_id INT         NOT NULL REFERENCES painel_cliente (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS painel_cliente_loja_cliente ON painel_cliente_loja (cliente_id);
