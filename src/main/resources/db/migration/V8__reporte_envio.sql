CREATE TABLE reporte_envio (
    id BIGSERIAL PRIMARY KEY,
    mes VARCHAR(7) NOT NULL,
    destino VARCHAR(200) NOT NULL,
    manual BOOLEAN NOT NULL DEFAULT FALSE,
    enviado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_reporte_envio_mes ON reporte_envio (mes);
