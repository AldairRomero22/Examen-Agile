package pe.castillo.pago;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "pago_tarjeta")
public class PagoTarjeta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "obligacion_id", nullable = false, updatable = false)
    private Long obligacionId;

    @Column(name = "metodo_pago_id", nullable = false, updatable = false)
    private Long metodoPagoId;

    @Column(nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Column(nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal mora = BigDecimal.ZERO;

    @Column(nullable = false, length = 12)
    private String estado = "PROCESANDO";

    @Column(name = "cargo_ref", length = 80)
    private String cargoRef;

    @Column(length = 300)
    private String mensaje;

    @Column(name = "destino_nombre", nullable = false, updatable = false, length = 150)
    private String destinoNombre;

    @Column(name = "destino_documento", nullable = false, updatable = false, length = 11)
    private String destinoDocumento;

    @Column(name = "destino_banco", nullable = false, updatable = false, length = 60)
    private String destinoBanco;

    @Column(name = "destino_cci", nullable = false, updatable = false, length = 20)
    private String destinoCci;

    @Column(nullable = false, length = 12)
    private String abono = "POR_ABONAR";

    @Column(name = "pagado_por", nullable = false, updatable = false)
    private Long pagadoPor;

    @Column(name = "creado_en", insertable = false, updatable = false)
    private OffsetDateTime creadoEn;

    protected PagoTarjeta() { }

    public PagoTarjeta(Long obligacionId, Long metodoPagoId, BigDecimal monto, String destinoNombre,
                       String destinoDocumento, String destinoBanco, String destinoCci, Long pagadoPor) {
        this.obligacionId = obligacionId;
        this.metodoPagoId = metodoPagoId;
        this.monto = monto;
        this.destinoNombre = destinoNombre;
        this.destinoDocumento = destinoDocumento;
        this.destinoBanco = destinoBanco;
        this.destinoCci = destinoCci;
        this.pagadoPor = pagadoPor;
    }

    public Long getId() { return id; }
    public Long getObligacionId() { return obligacionId; }
    public Long getMetodoPagoId() { return metodoPagoId; }
    public BigDecimal getMonto() { return monto; }
    public BigDecimal getMora() { return mora; }

    /** Parte del monto cobrado que es mora (se fija antes de guardar el pago). */
    public void incluirMora(BigDecimal mora) {
        this.mora = mora;
    }
    public String getEstado() { return estado; }
    public String getCargoRef() { return cargoRef; }
    public String getMensaje() { return mensaje; }
    public String getDestinoNombre() { return destinoNombre; }
    public String getDestinoDocumento() { return destinoDocumento; }
    public String getDestinoBanco() { return destinoBanco; }
    public String getDestinoCci() { return destinoCci; }
    public String getAbono() { return abono; }
    public Long getPagadoPor() { return pagadoPor; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }

    public void aprobar(String cargo) {
        this.estado = "APROBADO";
        this.cargoRef = cargo;
        this.mensaje = null;
    }

    public void rechazar(String motivo) {
        this.estado = "RECHAZADO";
        this.mensaje = motivo == null ? null : (motivo.length() > 300 ? motivo.substring(0, 300) : motivo);
    }

    public void marcarAbonado() {
        this.abono = "ABONADO";
    }
}
