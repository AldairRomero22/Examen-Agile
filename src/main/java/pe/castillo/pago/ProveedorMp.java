package pe.castillo.pago;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Cuenta de Mercado Pago que el proveedor autorizó: ahí llega el dinero de sus cobros. */
@Entity
@Table(name = "proveedor_mp")
public class ProveedorMp {

    @Id
    @Column(name = "proveedor_id")
    private Long proveedorId;

    @Column(name = "mp_usuario", nullable = false, length = 30)
    private String mpUsuario;

    @Column(name = "access_token", nullable = false, length = 300)
    private String accessToken;

    @Column(name = "refresh_token", nullable = false, length = 300)
    private String refreshToken;

    @Column(name = "expira_en", nullable = false)
    private OffsetDateTime expiraEn;

    @Column(name = "conectado_en", insertable = false, updatable = false)
    private OffsetDateTime conectadoEn;

    protected ProveedorMp() { }

    public ProveedorMp(Long proveedorId, String mpUsuario, String accessToken, String refreshToken, OffsetDateTime expiraEn) {
        this.proveedorId = proveedorId;
        this.mpUsuario = mpUsuario;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiraEn = expiraEn;
    }

    public Long getProveedorId() { return proveedorId; }
    public String getMpUsuario() { return mpUsuario; }
    public String getAccessToken() { return accessToken; }
    public String getRefreshToken() { return refreshToken; }
    public OffsetDateTime getExpiraEn() { return expiraEn; }
    public OffsetDateTime getConectadoEn() { return conectadoEn; }

    public void actualizar(String mpUsuario, String accessToken, String refreshToken, OffsetDateTime expiraEn) {
        this.mpUsuario = mpUsuario;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiraEn = expiraEn;
    }
}
