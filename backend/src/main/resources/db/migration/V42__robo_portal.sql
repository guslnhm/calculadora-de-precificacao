-- Robô do Portal do iFood (Playwright, no Railway): lê o funil de conversão (Desempenho > Cardápio) pela tela e
-- preenche o que falta no site.

-- Sessão do Portal (cookies/armazenamento do navegador), criptografada com AES-GCM (chave em ROBO_PORTAL_CHAVE).
CREATE TABLE IF NOT EXISTS robo_portal_sessao (
    id          SMALLINT PRIMARY KEY CHECK (id = 1),
    conteudo    BYTEA        NOT NULL,
    nonce       BYTEA        NOT NULL,
    salva_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expirada_em TIMESTAMPTZ
);

-- Cada execução do robô.
CREATE TABLE IF NOT EXISTS robo_portal_execucao (
    id        BIGSERIAL PRIMARY KEY,
    inicio    TIMESTAMPTZ NOT NULL DEFAULT now(),
    fim       TIMESTAMPTZ,
    situacao  VARCHAR(30) NOT NULL DEFAULT 'RODANDO',
    tarefas   INTEGER     NOT NULL DEFAULT 0,
    ok        INTEGER     NOT NULL DEFAULT 0,
    erros     INTEGER     NOT NULL DEFAULT 0,
    mensagem  VARCHAR(2000)
);

-- Funil lido do Portal, por loja e período.
CREATE TABLE IF NOT EXISTS painel_funil (
    chave         VARCHAR(200) NOT NULL,
    inicio        DATE         NOT NULL,
    fim           DATE         NOT NULL,
    visitas       INTEGER,
    visualizacoes INTEGER,
    sacola        INTEGER,
    revisao       INTEGER,
    concluidos    INTEGER,
    conversao     NUMERIC(7, 4),
    coletado_em   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (chave, inicio, fim)
);
