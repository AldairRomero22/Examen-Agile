package pe.castillo.aviso;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "aviso_envio")
public class AvisoEnvio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "obligacion_id", nullable = false)
    private Long obligacionId;

    @Column(nullable = false)
    private LocalDate dia;

    protected AvisoEnvio() { }

    public AvisoEnvio(Long obligacionId, LocalDate dia) {
        this.obligacionId = obligacionId;
        this.dia = dia;
    }
}
