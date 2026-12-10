package pe.castillo.aviso;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "aviso_clave")
public class AvisoClave {

    @Id
    private Short id;

    @Column(nullable = false)
    private String publica;

    @Column(nullable = false)
    private String privada;

    protected AvisoClave() { }

    public AvisoClave(String publica, String privada) {
        this.id = 1;
        this.publica = publica;
        this.privada = privada;
    }

    public String getPublica() {
        return publica;
    }

    public String getPrivada() {
        return privada;
    }
}
