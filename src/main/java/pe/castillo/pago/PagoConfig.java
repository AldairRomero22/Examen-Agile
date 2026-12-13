package pe.castillo.pago;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;

@Configuration
public class PagoConfig {

    @Bean
    public PasarelaPago pasarelaPago(ObjectMapper json,
                                     @Value("${castillo.pago.proveedor:}") String proveedor,
                                     @Value("${castillo.pago.culqi.clave-secreta:}") String claveSecreta,
                                     @Value("${castillo.pago.culqi.clave-publica:}") String clavePublica,
                                     @Value("${castillo.demo:false}") boolean demo) {
        boolean real = !demo
                && !"simulado".equalsIgnoreCase(proveedor.trim())
                && !claveSecreta.isBlank()
                && !clavePublica.isBlank();
        return real ? new PasarelaCulqi(json, claveSecreta.trim(), clavePublica.trim()) : new PasarelaSimulada();
    }
}
