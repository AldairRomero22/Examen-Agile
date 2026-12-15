package pe.castillo.pago;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Tarjeta guardada dentro de la cuenta de Mercado Pago de un proveedor (solo identificadores, nunca datos de la tarjeta). */
@Entity
@Table(name = "proveedor_tarjeta")
public class ProveedorTarjeta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "proveedor_id", nullable = false)
    private Long proveedorId;

    @Column(name = "metodo_pago_id", nullable = false)
    private Long metodoPagoId;

    @Column(name = "mp_cliente", nullable = false, length = 40)
    private String mpCliente;

    @Column(name = "mp_tarjeta", nullable = false, length = 40)
    private String mpTarjeta;

    protected ProveedorTarjeta() { }

    public ProveedorTarjeta(Long proveedorId, Long metodoPagoId, String mpCliente, String mpTarjeta) {
        this.proveedorId = proveedorId;
        this.metodoPagoId = metodoPagoId;
        this.mpCliente = mpCliente;
        this.mpTarjeta = mpTarjeta;
    }

    public Long getId() { return id; }
    public Long getProveedorId() { return proveedorId; }
    public Long getMetodoPagoId() { return metodoPagoId; }
    public String getMpCliente() { return mpCliente; }
    public String getMpTarjeta() { return mpTarjeta; }
}
