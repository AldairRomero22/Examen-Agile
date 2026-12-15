package pe.castillo.pago;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProveedorTarjetaRepository extends JpaRepository<ProveedorTarjeta, Long> {

    Optional<ProveedorTarjeta> findByProveedorIdAndMetodoPagoId(Long proveedorId, Long metodoPagoId);
}
