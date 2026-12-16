-- Alteração de cardápio marcada no site (botão do boletim), por loja do painel e semana (segunda-feira).
-- O histórico continua vindo da base antiga (painel_bi_periodo, só leitura); aqui ficam as marcações novas
-- e as correções: marcado = false desfaz uma marcação que veio do histórico.
CREATE TABLE IF NOT EXISTS painel_alteracao_cardapio (
    chave          VARCHAR(200) NOT NULL,
    semana         DATE         NOT NULL,
    marcado        BOOLEAN      NOT NULL,
    atualizado_por VARCHAR(200),
    atualizado_em  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (chave, semana)
);
