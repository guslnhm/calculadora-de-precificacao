-- Lojas que não são mais atendidas: somem da carteira e do boletim da equipe (os dados continuam guardados).
CREATE TABLE IF NOT EXISTS painel_loja_inativa (
    chave         VARCHAR(80) PRIMARY KEY,
    desde         TIMESTAMPTZ NOT NULL DEFAULT now(),
    desativada_por VARCHAR(120)
);
