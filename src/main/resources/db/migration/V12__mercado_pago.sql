ALTER TABLE metodo_pago ADD COLUMN mp_cliente VARCHAR(40);
ALTER TABLE metodo_pago ADD COLUMN mp_metodo VARCHAR(30);
ALTER TABLE metodo_pago ADD COLUMN mp_emisor VARCHAR(20);

CREATE TABLE proveedor_mp (
    proveedor_id BIGINT PRIMARY KEY REFERENCES proveedor (id),
    mp_usuario VARCHAR(30) NOT NULL,
    access_token VARCHAR(300) NOT NULL,
    refresh_token VARCHAR(300) NOT NULL,
    expira_en TIMESTAMPTZ NOT NULL,
    conectado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);
