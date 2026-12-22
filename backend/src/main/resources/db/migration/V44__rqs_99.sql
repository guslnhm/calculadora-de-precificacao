-- RQS (pontuação de qualidade do restaurante) da 99Food: não há API; lido do 99 Admin pela tela (rotina) ou
-- lançado pela equipe. Uma leitura por loja e dia (o dia em que o 99 Admin diz que a pontuação foi atualizada).
CREATE TABLE IF NOT EXISTS rqs_leitura (
    shop_id        VARCHAR(32)  NOT NULL,
    dia            DATE         NOT NULL,
    nota           NUMERIC(4, 1) NOT NULL,
    online         NUMERIC(5, 1),
    online_pts     NUMERIC(2, 1),
    fotos          NUMERIC(5, 1),
    fotos_pts      NUMERIC(2, 1),
    cancelamentos  NUMERIC(5, 1),
    cancelamentos_pts NUMERIC(2, 1),
    itens          NUMERIC(5, 1),
    itens_pts      NUMERIC(2, 1),
    avaliacao      NUMERIC(3, 1),
    avaliacao_pts  NUMERIC(2, 1),
    pedidos_30d    INTEGER,
    fonte          VARCHAR(20)  NOT NULL DEFAULT 'MANUAL',
    observacao     VARCHAR(500),
    lido_por       VARCHAR(200),
    lido_em        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (shop_id, dia)
);

-- Resultado oficial de cada mês ("Resultados da avaliação atual"): nota do último dia e as vantagens recebidas.
CREATE TABLE IF NOT EXISTS rqs_mes (
    shop_id    VARCHAR(32)  NOT NULL,
    mes        DATE         NOT NULL,
    nota       NUMERIC(4, 1) NOT NULL,
    vantagens  VARCHAR(300),
    lido_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (shop_id, mes)
);

-- Campanhas de coparticipação abertas na Central de ofertas da 99 (para o simulador).
CREATE TABLE IF NOT EXISTS rqs_campanha (
    id         BIGSERIAL PRIMARY KEY,
    nome       VARCHAR(200) NOT NULL,
    descontos  VARCHAR(100),
    subsidio   NUMERIC(5, 2) NOT NULL,
    inicio     DATE,
    fim        DATE,
    lida_em    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
