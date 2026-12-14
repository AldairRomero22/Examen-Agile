package pe.castillo.pago;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "metodo_pago")
public class MetodoPago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String alias;

    @Column(nullable = false, length = 20)
    private String tipo;

    @Column(nullable = false, length = 20)
    private String marca;

    @Column(nullable = false, length = 4)
    private String ultimos4;

    @Column(nullable = false, length = 80)
    private String referencia;

    @Column(nullable = false, length = 120)
    private String correo;

    @Column(nullable = false)
    private boolean predeterminado = false;

    @Column(nullable = false)
    private boolean activo = true;

    @Column(name = "mp_cliente", length = 40)
    private String mpCliente;

    @Column(name = "mp_metodo", length = 30)
    private String mpMetodo;

    @Column(name = "mp_emisor", length = 20)
    private String mpEmisor;

    @Column(name = "creado_por", nullable = false, updatable = false)
    private Long creadoPor;

    @Column(name = "creado_en", insertable = false, updatable = false)
    private OffsetDateTime creadoEn;

    protected MetodoPago() { }

    public MetodoPago(String alias, String tipo, String marca, String ultimos4, String referencia, String correo, Long creadoPor) {
        this.alias = alias;
        this.tipo = tipo;
        this.marca = marca;
        this.ultimos4 = ultimos4;
        this.referencia = referencia;
        this.correo = correo;
        this.creadoPor = creadoPor;
    }

    public Long getId() { return id; }
    public String getAlias() { return alias; }
    public String getTipo() { return tipo; }
    public String getMarca() { return marca; }
    public String getUltimos4() { return ultimos4; }
    public String getReferencia() { return referencia; }
    public String getCorreo() { return correo; }
    public boolean isPredeterminado() { return predeterminado; }
    public boolean isActivo() { return activo; }
    public Long getCreadoPor() { return creadoPor; }
    public String getMpCliente() { return mpCliente; }
    public String getMpMetodo() { return mpMetodo; }
    public String getMpEmisor() { return mpEmisor; }

    public void datosMercadoPago(String cliente, String metodo, String emisor) {
        this.mpCliente = cliente;
        this.mpMetodo = metodo;
        this.mpEmisor = emisor == null || emisor.isBlank() ? null : emisor;
    }
    public OffsetDateTime getCreadoEn() { return creadoEn; }

    public void marcarPredeterminado(boolean valor) {
        this.predeterminado = valor && activo;
    }

    public void desactivar() {
        this.activo = false;
        this.predeterminado = false;
    }
}
