-- Parte del cobro con tarjeta que corresponde a mora (monto = deuda + mora)
ALTER TABLE pago_tarjeta ADD COLUMN mora NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (mora >= 0);
