package pe.castillo.aviso;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import pe.castillo.config.NegocioException;

@RestController
public class AvisoController {

    private final AvisoService avisos;

    public AvisoController(AvisoService avisos) {
        this.avisos = avisos;
    }

    @GetMapping("/api/avisos/clave")
    public Clave clave() {
        return new Clave(avisos.clavePublica());
    }

    @PostMapping("/api/avisos/suscribir")
    public Respuesta suscribir(@RequestBody Suscribir cuerpo) {
        if (cuerpo == null || cuerpo.keys() == null) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "La suscripción no es válida");
        }
        avisos.suscribir(cuerpo.endpoint(), cuerpo.keys().p256dh(), cuerpo.keys().auth());
        return new Respuesta(avisos.avisarAhora());
    }

    @GetMapping("/api/salud")
    public Map<String, String> salud() {
        return Map.of("estado", "ok");
    }

    public record Clave(String publica) { }

    public record Respuesta(int avisados) { }

    public record Suscribir(String endpoint, Claves keys) {

        public record Claves(String p256dh, String auth) { }
    }
}
