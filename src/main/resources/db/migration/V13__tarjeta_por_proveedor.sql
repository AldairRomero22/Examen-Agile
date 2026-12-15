-- La tarjeta se guarda dentro de la cuenta de Mercado Pago de cada proveedor (con su CVV una sola vez)
-- para poder cobrar después sin pedir el CVV.
CREATE TABLE proveedor_tarjeta (
    id BIGSERIAL PRIMARY KEY,
    proveedor_id BIGINT NOT NULL REFERENCES proveedor (id),
    metodo_pago_id BIGINT NOT NULL REFERENCES metodo_pago (id),
    mp_cliente VARCHAR(40) NOT NULL,
    mp_tarjeta VARCHAR(40) NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (proveedor_id, metodo_pago_id)
);
