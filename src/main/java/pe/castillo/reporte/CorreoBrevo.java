package pe.castillo.reporte;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import pe.castillo.config.NegocioException;

@Component
public class CorreoBrevo {

    private static final Logger log = LoggerFactory.getLogger(CorreoBrevo.class);
    private static final URI ENDPOINT = URI.create("https://api.brevo.com/v3/smtp/email");

    private final HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final String claveApi;
    private final String remitente;
    private final String nombre;

    public CorreoBrevo(ObjectMapper json,
                       @Value("${castillo.correo.api-key:}") String claveApi,
                       @Value("${castillo.correo.remitente:}") String remitente,
                       @Value("${castillo.correo.nombre:Castillo}") String nombre) {
        this.json = json;
        this.claveApi = claveApi == null ? "" : claveApi.trim();
        this.remitente = remitente == null ? "" : remitente.trim();
        this.nombre = nombre == null || nombre.isBlank() ? "Castillo" : nombre.trim();
    }

    public boolean disponible() {
        return !claveApi.isEmpty() && !remitente.isEmpty();
    }

    public void enviar(String destino, String asunto, String html, String archivo, byte[] pdf) {
        if (!disponible()) {
            throw new NegocioException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El correo no está configurado: faltan BREVO_API_KEY y MAIL_USUARIO");
        }
        Map<String, Object> cuerpo = Map.of(
                "sender", Map.of("name", nombre, "email", remitente),
                "to", List.of(Map.of("email", destino)),
                "subject", asunto,
                "htmlContent", html,
                "attachment", List.of(Map.of("name", archivo, "content", Base64.getEncoder().encodeToString(pdf))));
        try {
            HttpRequest peticion = HttpRequest.newBuilder(ENDPOINT)
                    .timeout(Duration.ofSeconds(30))
                    .header("api-key", claveApi)
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(cuerpo)))
                    .build();
            HttpResponse<String> respuesta = cliente.send(peticion, HttpResponse.BodyHandlers.ofString());
            if (respuesta.statusCode() / 100 != 2) {
                log.warn("Brevo respondió {}: {}", respuesta.statusCode(), respuesta.body());
                throw new NegocioException(HttpStatus.BAD_GATEWAY, "El servicio de correo rechazó el envío");
            }
        } catch (IOException e) {
            log.warn("No se pudo conectar con Brevo: {}", e.getMessage());
            throw new NegocioException(HttpStatus.BAD_GATEWAY, "No se pudo conectar con el servicio de correo");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NegocioException(HttpStatus.BAD_GATEWAY, "El envío del correo se interrumpió");
        }
    }
}
