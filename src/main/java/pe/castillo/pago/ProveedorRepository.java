package pe.castillo.pago;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProveedorRepository extends JpaRepository<Proveedor, Long> {

    List<Proveedor> findByActivoTrueOrderByNombreAsc();

    Optional<Proveedor> findByIdAndActivoTrue(Long id);

    Optional<Proveedor> findByDocumentoAndActivoTrue(String documento);

    boolean existsByDocumentoAndActivoTrue(String documento);
}
