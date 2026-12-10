package pe.castillo.aviso;

import java.time.LocalDate;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AvisoEnvioRepository extends JpaRepository<AvisoEnvio, Long> {

    boolean existsByObligacionIdAndDia(Long obligacionId, LocalDate dia);
}
