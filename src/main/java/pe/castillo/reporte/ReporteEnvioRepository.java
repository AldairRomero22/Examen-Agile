package pe.castillo.reporte;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReporteEnvioRepository extends JpaRepository<ReporteEnvio, Long> {

    boolean existsByMes(String mes);
}
