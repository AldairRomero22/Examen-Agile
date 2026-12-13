package pe.castillo.pago;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import pe.castillo.config.NegocioException;

public class PasarelaCulqi implements PasarelaPago {

    private static final Logger log = LoggerFactory.getLogger(PasarelaCulqi.class);
    private static final String API = "https://api.culqi.com/v2";
    private static final String VENTA_EXITOSA = "venta_exitosa";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final String claveSecreta;
    private final String clavePublica;

    public PasarelaCulqi(ObjectMapper json, String claveSecreta, String clavePublica) {
        this.json = json;
        this.claveSecreta = claveSecreta;
        this.clavePublica = clavePublica;
    }

    @Override
    public String nombre() {
        return "culqi";
    }

    @Override
    public String clavePublica() {
        return clavePublica;
    }

    @Override
    public String registrarTarjeta(NuevaTarjeta tarjeta) {
        String cliente = clienteDe(tarjeta);
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("customer_id", cliente);
        cuerpo.put("token_id", tarjeta.tokenId());
        Respuesta r = enviar("/cards", cuerpo);
        String id = r.cuerpo().path("id").asText("");
        if (r.estado() / 100 != 2 || id.isEmpty()) {
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY, mensajeDe(r.cuerpo(), "No se pudo guardar la tarjeta"));
        }
        return id;
    }

    @Override
    public Cargo cobrar(String tarjeta, String correo, BigDecimal monto, String descripcion, String referencia) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("amount", monto.movePointRight(2).setScale(0, RoundingMode.HALF_UP).intValueExact());
        cuerpo.put("currency_code", "PEN");
        cuerpo.put("email", correo);
        cuerpo.put("source_id", tarjeta);
        cuerpo.put("description", recortar(descripcion, 80));
        cuerpo.put("metadata", Map.of("referencia", referencia));
        Respuesta r = enviar("/charges", cuerpo);
        String id = r.cuerpo().path("id").asText("");
        JsonNode resultado = r.cuerpo().path("outcome").path("type");
        boolean creado = r.estado() / 100 == 2 && !id.isEmpty();
        boolean aprobado = creado && (resultado.isMissingNode() || VENTA_EXITOSA.equals(resultado.asText()));
        if (aprobado) {
            return new Cargo(id, true, "Cobro aprobado");
        }
        return new Cargo(id.isEmpty() ? null : id, false, mensajeDe(r.cuerpo(), "El banco no aprobó el cobro"));
    }

    private String clienteDe(NuevaTarjeta t) {
        Respuesta existente = enviar("/customers?limit=1&email=" + URLEncoder.encode(t.correo(), StandardCharsets.UTF_8), null);
        JsonNode primero = existente.cuerpo().path("data").path(0);
        if (existente.estado() / 100 == 2 && t.correo().equalsIgnoreCase(primero.path("email").asText(""))
                && !primero.path("id").asText("").isEmpty()) {
            return primero.path("id").asText();
        }
        Map<String, Object> cliente = new LinkedHashMap<>();
        cliente.put("first_name", t.nombres());
        cliente.put("last_name", t.apellidos());
        cliente.put("email", t.correo());
        cliente.put("address", t.direccion());
        cliente.put("address_city", "Lima");
        cliente.put("country_code", "PE");
        cliente.put("phone_number", t.telefono());
        Respuesta creado = enviar("/customers", cliente);
        String id = creado.cuerpo().path("id").asText("");
        if (creado.estado() / 100 != 2 || id.isEmpty()) {
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY, mensajeDe(creado.cuerpo(), "No se pudo registrar al titular de la tarjeta"));
        }
        return id;
    }

    private Respuesta enviar(String ruta, Object cuerpo) {
        try {
            HttpRequest.Builder peticion = HttpRequest.newBuilder(URI.create(API + ruta))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + claveSecreta)
                    .header("Accept", "application/json");
            if (cuerpo == null) {
                peticion.GET();
            } else {
                peticion.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(cuerpo)));
            }
            HttpResponse<String> respuesta = http.send(peticion.build(), HttpResponse.BodyHandlers.ofString());
            String texto = respuesta.body();
            JsonNode nodo = texto == null || texto.isBlank() ? json.createObjectNode() : json.readTree(texto);
            return new Respuesta(respuesta.statusCode(), nodo);
        } catch (ConnectException | UnknownHostException | HttpConnectTimeoutException e) {
            log.warn("No se pudo conectar con Culqi: {}", e.getMessage());
            throw new NegocioException(HttpStatus.BAD_GATEWAY, "No se pudo conectar con el servicio de pagos. No se cobró nada");
        } catch (IOException e) {
            log.warn("La respuesta de Culqi no llegó completa: {}", e.getMessage());
            throw new NegocioException(HttpStatus.GATEWAY_TIMEOUT,
                    "No se pudo confirmar la respuesta del servicio de pagos. Revisa tu panel de Culqi antes de reintentar");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NegocioException(HttpStatus.GATEWAY_TIMEOUT, "La operación se interrumpió. Revisa tu panel de Culqi antes de reintentar");
        }
    }

    private static String mensajeDe(JsonNode cuerpo, String defecto) {
        for (String ruta : new String[] {"user_message", "merchant_message"}) {
            String valor = cuerpo.path(ruta).asText("");
            if (!valor.isBlank()) {
                return valor;
            }
        }
        String saliente = cuerpo.path("outcome").path("user_message").asText("");
        return saliente.isBlank() ? defecto : saliente;
    }

    private static String recortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    private record Respuesta(int estado, JsonNode cuerpo) { }
}
