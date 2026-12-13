package pe.castillo.pago;

import java.math.BigDecimal;
import java.util.UUID;

public class PasarelaSimulada implements PasarelaPago {

    @Override
    public String nombre() {
        return "simulado";
    }

    @Override
    public String clavePublica() {
        return "";
    }

    @Override
    public String registrarTarjeta(NuevaTarjeta tarjeta) {
        return "crd_sim_" + corto();
    }

    @Override
    public Cargo cobrar(String tarjeta, String correo, BigDecimal monto, String descripcion, String referencia) {
        return new Cargo("chr_sim_" + corto(), true, "Cobro simulado aprobado");
    }

    private static String corto() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
