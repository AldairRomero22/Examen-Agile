CREATE TABLE proveedor (
    id BIGSERIAL PRIMARY KEY,
    nombre VARCHAR(150) NOT NULL,
    documento VARCHAR(11) NOT NULL,
    banco VARCHAR(60) NOT NULL,
    cci VARCHAR(20) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    creado_por BIGINT NOT NULL REFERENCES usuario (id),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_proveedor_documento CHECK (documento ~ '^([0-9]{8}|[0-9]{11})$'),
    CONSTRAINT ck_proveedor_cci CHECK (cci ~ '^[0-9]{20}$')
);

CREATE UNIQUE INDEX ux_proveedor_documento ON proveedor (documento) WHERE activo;

CREATE TABLE pago_tarjeta (
    id BIGSERIAL PRIMARY KEY,
    obligacion_id BIGINT NOT NULL REFERENCES obligacion (id),
    metodo_pago_id BIGINT NOT NULL REFERENCES metodo_pago (id),
    monto NUMERIC(12,2) NOT NULL CHECK (monto > 0),
    estado VARCHAR(12) NOT NULL CHECK (estado IN ('PROCESANDO', 'APROBADO', 'RECHAZADO')),
    cargo_ref VARCHAR(80),
    mensaje VARCHAR(300),
    destino_nombre VARCHAR(150) NOT NULL,
    destino_documento VARCHAR(11) NOT NULL,
    destino_banco VARCHAR(60) NOT NULL,
    destino_cci VARCHAR(20) NOT NULL,
    abono VARCHAR(12) NOT NULL DEFAULT 'POR_ABONAR' CHECK (abono IN ('POR_ABONAR', 'ABONADO')),
    pagado_por BIGINT NOT NULL REFERENCES usuario (id),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_pago_tarjeta_vigente ON pago_tarjeta (obligacion_id) WHERE estado IN ('PROCESANDO', 'APROBADO');
CREATE INDEX ix_pago_tarjeta_obligacion ON pago_tarjeta (obligacion_id);
