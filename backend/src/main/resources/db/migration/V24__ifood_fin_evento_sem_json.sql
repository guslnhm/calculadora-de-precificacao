-- Os lançamentos do Financeiro guardavam a resposta inteira do iFood (json) em cada linha: com 121 lojas a tabela
-- encheu o disco do Postgres. As colunas lidas já têm tudo o que o sistema usa; a carga é refeita sem o json.
TRUNCATE TABLE ifood_fin_evento;
ALTER TABLE ifood_fin_evento DROP COLUMN IF EXISTS json;
