CREATE TABLE metodo_pago (
    id BIGSERIAL PRIMARY KEY,
    alias VARCHAR(60) NOT NULL,
    tipo VARCHAR(20) NOT NULL,
    marca VARCHAR(20) NOT NULL,
    ultimos4 VARCHAR(4) NOT NULL,
    referencia VARCHAR(80) NOT NULL,
    correo VARCHAR(120) NOT NULL,
    predeterminado BOOLEAN NOT NULL DEFAULT FALSE,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    creado_por BIGINT NOT NULL REFERENCES usuario (id),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_metodo_pago_ultimos4 CHECK (ultimos4 ~ '^[0-9]{4}$'),
    CONSTRAINT ck_metodo_pago_predeterminado_activo CHECK (NOT predeterminado OR activo)
);

CREATE UNIQUE INDEX ux_metodo_pago_referencia ON metodo_pago (referencia);
CREATE UNIQUE INDEX ux_metodo_pago_predeterminado ON metodo_pago (predeterminado) WHERE predeterminado;
