package pe.castillo.pago;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "proveedor")
public class Proveedor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String nombre;

    @Column(nullable = false, length = 11)
    private String documento;

    @Column(nullable = false, length = 60)
    private String banco;

    @Column(nullable = false, length = 20)
    private String cci;

    @Column(nullable = false)
    private boolean activo = true;

    @Column(name = "creado_por", nullable = false, updatable = false)
    private Long creadoPor;

    @Column(name = "creado_en", insertable = false, updatable = false)
    private OffsetDateTime creadoEn;

    protected Proveedor() { }

    public Proveedor(String nombre, String documento, String banco, String cci, Long creadoPor) {
        this.nombre = nombre;
        this.documento = documento;
        this.banco = banco;
        this.cci = cci;
        this.creadoPor = creadoPor;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public String getDocumento() { return documento; }
    public String getBanco() { return banco; }
    public String getCci() { return cci; }
    public boolean isActivo() { return activo; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }

    public void desactivar() {
        this.activo = false;
    }
}
