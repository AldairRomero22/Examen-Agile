CREATE TABLE aviso_clave (
    id SMALLINT PRIMARY KEY,
    publica VARCHAR(200) NOT NULL,
    privada VARCHAR(200) NOT NULL
);

CREATE TABLE aviso_suscripcion (
    id BIGSERIAL PRIMARY KEY,
    endpoint TEXT NOT NULL UNIQUE,
    p256dh VARCHAR(200) NOT NULL,
    auth VARCHAR(100) NOT NULL,
    creada_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE aviso_envio (
    id BIGSERIAL PRIMARY KEY,
    obligacion_id BIGINT NOT NULL,
    dia DATE NOT NULL,
    CONSTRAINT uq_aviso_envio UNIQUE (obligacion_id, dia)
);
