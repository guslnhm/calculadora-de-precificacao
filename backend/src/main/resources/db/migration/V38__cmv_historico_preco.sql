-- Histórico de CMV com o preço do iFood de cada momento: dá para ver o CMV % daquela época.
ALTER TABLE item_cmv_historico ADD COLUMN IF NOT EXISTS preco NUMERIC(12, 2);
ALTER TABLE item_cmv_historico ADD COLUMN IF NOT EXISTS preco_anterior NUMERIC(12, 2);

-- o histórico começou há poucos dias (V35): os registros que já existem ficam com o preço de hoje
UPDATE item_cmv_historico h SET preco = i.preco_venda_atual_ifood
FROM itens i WHERE i.id = h.item_id AND h.preco IS NULL;

-- mudança de preço do iFood, por qualquer caminho (Atualizar, reajuste, importação, tela de Itens),
-- vira uma linha PRECO no histórico, com o CMV daquele momento (quem mudou: app.usuario, quando a tela informa)
CREATE OR REPLACE FUNCTION itens_preco_no_historico() RETURNS trigger AS $$
BEGIN
    IF NEW.preco_venda_atual_ifood IS NOT NULL
       AND NEW.preco_venda_atual_ifood IS DISTINCT FROM OLD.preco_venda_atual_ifood THEN
        INSERT INTO item_cmv_historico (item_id, cmv, anterior, fonte, usuario, preco, preco_anterior)
        VALUES (NEW.id, NULLIF(NEW.cmv, 0), NULLIF(NEW.cmv, 0), 'PRECO', NULLIF(current_setting('app.usuario', true), ''),
                NEW.preco_venda_atual_ifood, OLD.preco_venda_atual_ifood);
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS tg_itens_preco_no_historico ON itens;
CREATE TRIGGER tg_itens_preco_no_historico
    AFTER UPDATE OF preco_venda_atual_ifood ON itens
    FOR EACH ROW EXECUTE FUNCTION itens_preco_no_historico();
