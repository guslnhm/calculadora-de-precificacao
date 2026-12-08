-- Tempo de entrega médio da 99 (min), lançado à mão a partir do Portal 99Food.
ALTER TABLE painel_manual_99 ADD COLUMN IF NOT EXISTS tempo_entrega NUMERIC(6,1);
