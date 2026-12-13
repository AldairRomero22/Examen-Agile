package pe.castillo.pago;

import java.math.BigDecimal;

public interface PasarelaPago {

    String nombre();

    String clavePublica();

    String registrarTarjeta(NuevaTarjeta tarjeta);

    Cargo cobrar(String tarjeta, String correo, BigDecimal monto, String descripcion, String referencia);

    record NuevaTarjeta(String tokenId, String nombres, String apellidos, String correo, String telefono, String direccion) { }

    record Cargo(String id, boolean aprobado, String mensaje) { }
}
