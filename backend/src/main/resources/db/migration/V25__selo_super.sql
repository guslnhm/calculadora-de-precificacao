-- Selo Super do iFood.
-- O nível oficial (1 a 5; o selo é o nível 5) só aparece no Portal do Parceiro: a equipe registra o de cada loja
-- a cada atualização do iFood (todo dia 10). "competencia" é a data da atualização (sempre dia 10).
CREATE TABLE IF NOT EXISTS super_nivel (
    chave          VARCHAR(80)  NOT NULL,
    competencia    DATE         NOT NULL,
    nivel          SMALLINT     NOT NULL CHECK (nivel BETWEEN 1 AND 5),
    registrado_por VARCHAR(120),
    registrado_em  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (chave, competencia)
);

-- Nota e quantidade de avaliações de cada loja (API de avaliações do iFood), lidas uma vez por dia.
-- status: OK, SEM_ACESSO (o app não tem o módulo de avaliações ou a loja não autorizou) ou ERRO.
CREATE TABLE IF NOT EXISTS super_avaliacao (
    merchant_id   VARCHAR(80)  PRIMARY KEY,
    nota          NUMERIC(4,2),
    total         INTEGER,
    status        VARCHAR(20)  NOT NULL,
    detalhe       VARCHAR(300),
    atualizado_em TIMESTAMPTZ  NOT NULL DEFAULT now()
);
