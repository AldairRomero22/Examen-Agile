-- Nueva regla de verificación: el voucher debe estar pagado a quien corresponde (el beneficiario de la deuda)
ALTER TABLE comprobante  ADD COLUMN destinatario_leido VARCHAR(2000);
ALTER TABLE verificacion ADD COLUMN regla_destinatario BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE verificacion DROP CONSTRAINT ck_verificacion_resultado;
ALTER TABLE verificacion ADD CONSTRAINT ck_verificacion_resultado
    CHECK ((resultado = 'PAGADO') = (regla_monto AND regla_fecha AND regla_operacion AND regla_archivo AND regla_destinatario));
