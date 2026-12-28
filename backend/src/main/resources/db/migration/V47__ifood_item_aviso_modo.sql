-- Como cada loja recebe o aviso de item pausado no grupo do WhatsApp:
--   CAMPEOES = só quando um dos 5 mais vendidos é pausado (alerta sério)
--   TODOS    = qualquer item pausado, com o indicador de quando ele é do top 5
-- Loja sem linha aqui segue o padrão (MONITOR_ITENS_AVISAR_PAUSAS: false = CAMPEOES, true = TODOS).
CREATE TABLE IF NOT EXISTS ifood_item_aviso_modo (
    merchant_id    VARCHAR(64) PRIMARY KEY,
    modo           VARCHAR(10) NOT NULL CHECK (modo IN ('CAMPEOES', 'TODOS')),
    atualizado_por VARCHAR(120),
    atualizado_em  TIMESTAMPTZ NOT NULL DEFAULT now()
);
