package pe.castillo.aviso;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SuscripcionRepository extends JpaRepository<Suscripcion, Long> {

    Optional<Suscripcion> findByEndpoint(String endpoint);
}
