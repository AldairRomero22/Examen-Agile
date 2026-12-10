package pe.castillo.reporte;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "reporte_envio")
public class ReporteEnvio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 7)
    private String mes;

    @Column(nullable = false)
    private String destino;

    @Column(nullable = false)
    private boolean manual;

    @Column(name = "enviado_en", insertable = false, updatable = false)
    private OffsetDateTime enviadoEn;

    protected ReporteEnvio() { }

    public ReporteEnvio(String mes, String destino, boolean manual) {
        this.mes = mes;
        this.destino = destino;
        this.manual = manual;
    }
}
