-- Novos mentorados: acompanhamento das semanas depois da alteração de cardápio.
-- O dia exato da alteração (a marcação do boletim é por semana; sem dia aqui, vale a segunda-feira da semana marcada).
CREATE TABLE IF NOT EXISTS painel_acompanhamento (
    chave          VARCHAR(200) NOT NULL,
    semana         DATE         NOT NULL,
    dia            DATE         NOT NULL,
    atualizado_por VARCHAR(200),
    atualizado_em  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (chave, semana)
);

-- Por janela de 7 dias do acompanhamento (início = dia da alteração ± 7·n): visitas e conversão do Portal,
-- lançadas à mão, e a decisão/anotação da equipe.
CREATE TABLE IF NOT EXISTS painel_acompanhamento_semana (
    chave          VARCHAR(200) NOT NULL,
    inicio         DATE         NOT NULL,
    visitas        INTEGER,
    conversao      NUMERIC(7, 4),
    decisao        VARCHAR(20),
    anotacao       VARCHAR(1000),
    atualizado_por VARCHAR(200),
    atualizado_em  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (chave, inicio)
);
