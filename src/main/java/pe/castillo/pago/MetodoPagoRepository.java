package pe.castillo.pago;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface MetodoPagoRepository extends JpaRepository<MetodoPago, Long> {

    List<MetodoPago> findByActivoTrueOrderByPredeterminadoDescIdAsc();

    Optional<MetodoPago> findByIdAndActivoTrue(Long id);

    Optional<MetodoPago> findFirstByActivoTrueAndPredeterminadoTrue();

    long countByActivoTrue();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update MetodoPago m set m.predeterminado = false where m.predeterminado = true")
    int quitarPredeterminado();
}
