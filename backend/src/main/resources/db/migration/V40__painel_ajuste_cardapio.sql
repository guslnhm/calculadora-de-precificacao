-- Ajustes no cardápio: mudanças menores feitas pela consultoria, várias por semana se preciso, cada uma com o dia
-- e uma descrição do que foi feito. Só marcam o gráfico para análise; não mexem nos recordes (isso é da
-- "alteração de cardápio", painel_alteracao_cardapio).
CREATE TABLE IF NOT EXISTS painel_ajuste_cardapio (
    id         BIGSERIAL PRIMARY KEY,
    chave      VARCHAR(200) NOT NULL,
    dia        DATE         NOT NULL,
    descricao  VARCHAR(500) NOT NULL,
    criado_por VARCHAR(200),
    criado_em  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    editado_por VARCHAR(200),
    editado_em TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS painel_ajuste_cardapio_chave_dia ON painel_ajuste_cardapio (chave, dia);
