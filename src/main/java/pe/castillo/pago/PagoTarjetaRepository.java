package pe.castillo.pago;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PagoTarjetaRepository extends JpaRepository<PagoTarjeta, Long> {

    Optional<PagoTarjeta> findFirstByObligacionIdAndEstadoOrderByIdDesc(Long obligacionId, String estado);
}
