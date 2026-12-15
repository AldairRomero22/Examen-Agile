package pe.castillo.pago;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import pe.castillo.config.NegocioException;

/**
 * Cobros con Mercado Pago:
 * - El proveedor autoriza su cuenta con un enlace (OAuth) y el dinero llega a su saldo de Mercado Pago.
 * - La tarjeta se guarda una vez en Mercado Pago (con CVV) y después se cobra sin pedirlo.
 * El CVV y el número de tarjeta nunca pasan por este servidor.
 */
@Service
public class MercadoPagoService {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoService.class);
    private static final String API = "https://api.mercadopago.com";
    private static final String AUTORIZAR = "https://auth.mercadopago.com.pe/authorization";
    private static final long VALIDEZ_ENLACE_SEGUNDOS = 48L * 3600L;
    private static final long CADUCIDAD_POR_DEFECTO_SEGUNDOS = 15552000L;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final ProveedorMpRepository conexiones;
    private final ProveedorTarjetaRepository vinculos;
    private final String accessToken;
    private final String publicKey;
    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final boolean habilitado;

    public MercadoPagoService(ObjectMapper json, ProveedorMpRepository conexiones, ProveedorTarjetaRepository vinculos,
                              @Value("${castillo.pago.mp.access-token:}") String accessToken,
                              @Value("${castillo.pago.mp.public-key:}") String publicKey,
                              @Value("${castillo.pago.mp.client-id:}") String clientId,
                              @Value("${castillo.pago.mp.client-secret:}") String clientSecret,
                              @Value("${castillo.pago.mp.redirect-uri:}") String redirectUri,
                              @Value("${castillo.pago.proveedor:}") String proveedor,
                              @Value("${castillo.demo:false}") boolean demo) {
        this.json = json;
        this.conexiones = conexiones;
        this.vinculos = vinculos;
        this.accessToken = limpio(accessToken);
        this.publicKey = limpio(publicKey);
        this.clientId = limpio(clientId);
        this.clientSecret = limpio(clientSecret);
        this.redirectUri = limpio(redirectUri);
        String elegido = limpio(proveedor);
        this.habilitado = !demo
                && !"simulado".equalsIgnoreCase(elegido)
                && !"culqi".equalsIgnoreCase(elegido)
                && !this.accessToken.isEmpty()
                && !this.publicKey.isEmpty()
                && !this.clientId.isEmpty()
                && !this.clientSecret.isEmpty()
                && !this.redirectUri.isEmpty();
    }

    public boolean habilitado() {
        return habilitado;
    }

    public String clavePublica() {
        return publicKey;
    }

    public boolean conectado(Long proveedorId) {
        return conexiones.existsById(proveedorId);
    }

    /** Enlace que el proveedor abre para autorizar su cuenta de Mercado Pago. */
    public String enlaceAutorizacion(Long proveedorId) {
        exigirHabilitado();
        return AUTORIZAR + "?client_id=" + codificar(clientId)
                + "&response_type=code&platform_id=mp"
                + "&state=" + codificar(firmar(proveedorId))
                + "&redirect_uri=" + codificar(redirectUri);
    }

    /** Recibe el código que devuelve Mercado Pago y guarda la cuenta del proveedor. */
    public void conectar(String code, String state) {
        exigirHabilitado();
        Long proveedorId = proveedorDe(state);
        if (code == null || code.isBlank()) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "Mercado Pago no envió el código de autorización");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        form.put("grant_type", "authorization_code");
        form.put("code", code.trim());
        form.put("redirect_uri", redirectUri);
        Respuesta r = enviarForm("/oauth/token", form);
        guardarConexion(proveedorId, r);
    }

    /** Guarda la tarjeta en Mercado Pago a partir del token que generó el formulario seguro. */
    public TarjetaGuardada guardarTarjeta(String token, String correo) {
        exigirHabilitado();
        String cliente = clienteDe(correo, accessToken);
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("token", token);
        Respuesta r = enviarJson("/v1/customers/" + cliente + "/cards", accessToken, null, cuerpo);
        JsonNode t = r.cuerpo();
        String id = t.path("id").asText("");
        if (r.estado() / 100 != 2 || id.isEmpty()) {
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY, mensajeDe(t, "No se pudo guardar la tarjeta"));
        }
        JsonNode medio = t.path("payment_method");
        String nombreMarca = medio.path("name").asText("Tarjeta");
        String marca = nombreMarca.isBlank() ? "Tarjeta" : recortar(nombreMarca, 20);
        String tipoApi = medio.path("payment_type_id").asText("");
        String tipo = "credit_card".equals(tipoApi) ? "Crédito" : "debit_card".equals(tipoApi) ? "Débito" : "Tarjeta";
        return new TarjetaGuardada(cliente, id, t.path("last_four_digits").asText(""), marca, tipo,
                medio.path("id").asText(""), t.path("issuer").path("id").asText(""));
    }

    /** Indica si la tarjeta ya está guardada en la cuenta de Mercado Pago de ese proveedor (cobro sin CVV). */
    public boolean tarjetaVinculada(Long proveedorId, Long metodoId) {
        return vinculos.findByProveedorIdAndMetodoPagoId(proveedorId, metodoId).isPresent();
    }

    /**
     * Cobra y el dinero llega a la cuenta de Mercado Pago del proveedor.
     * Si la tarjeta ya está guardada en la cuenta de ese proveedor se cobra sin CVV; si no, el primer cobro usa
     * el token del formulario seguro (con CVV) y la tarjeta se guarda para los siguientes.
     */
    public PasarelaPago.Cargo cobrar(MetodoPago metodo, Long proveedorId, BigDecimal monto, String descripcion,
                                     String referencia, PagoProveedorService.PrimerCobro primero) {
        exigirHabilitado();
        String tokenNuevo = primero == null ? null : primero.token();
        String correoNuevo = primero == null ? null : primero.correo();
        String acceso = accesoDelProveedor(proveedorId);
        ProveedorTarjeta vinculo = vinculos.findByProveedorIdAndMetodoPagoId(proveedorId, metodo.getId()).orElse(null);
        boolean hayToken = tokenNuevo != null && !tokenNuevo.isBlank();
        if (vinculo == null && !hayToken) {
            throw new NegocioException(HttpStatus.CONFLICT,
                    "Con este proveedor es la primera vez: ingresa los datos de la tarjeta una sola vez");
        }
        Respuesta r;
        if (vinculo != null) {
            String token = nuevoToken(vinculo.getMpTarjeta(), acceso);
            r = pagar(acceso, token, metodo, monto, descripcion, referencia, vinculo.getMpCliente(), null, null);
        } else {
            String correo = correoNuevo == null || correoNuevo.isBlank() ? metodo.getCorreo() : correoNuevo.trim();
            r = pagar(acceso, tokenNuevo.trim(), metodo, monto, descripcion, referencia, null, correo, primero);
        }
        JsonNode p = r.cuerpo();
        String id = p.path("id").asText("");
        String estado = p.path("status").asText("");
        if (r.estado() / 100 == 5) {
            throw new NegocioException(HttpStatus.GATEWAY_TIMEOUT,
                    "Mercado Pago no respondió bien. Revisa tu panel de Mercado Pago antes de reintentar");
        }
        if (r.estado() / 100 == 2 && "approved".equals(estado)) {
            if (vinculo == null) {
                vincular(proveedorId, metodo, acceso, tokenNuevo.trim(), correoNuevo);
            }
            return new PasarelaPago.Cargo(id, true, "Cobro aprobado");
        }
        if (r.estado() / 100 == 2 && ("in_process".equals(estado) || "pending".equals(estado) || "authorized".equals(estado))) {
            throw new NegocioException(HttpStatus.GATEWAY_TIMEOUT,
                    "El pago quedó en revisión en Mercado Pago (operación " + id + "). Revísalo en tu panel antes de reintentar");
        }
        if (r.estado() / 100 == 2) {
            return new PasarelaPago.Cargo(id.isEmpty() ? null : id, false, detalle(p.path("status_detail").asText("")));
        }
        log.warn("Mercado Pago rechazó el pago: {}", mensajeDe(p, "sin detalle"));
        return new PasarelaPago.Cargo(id.isEmpty() ? null : id, false, mensajeDe(p, "Mercado Pago no aprobó el cobro"));
    }

    /** Tras el primer cobro aprobado, guarda la tarjeta en la cuenta del proveedor para cobrar sin CVV después. */
    private void vincular(Long proveedorId, MetodoPago metodo, String acceso, String token, String correoNuevo) {
        try {
            String correo = correoNuevo == null || correoNuevo.isBlank() ? metodo.getCorreo() : correoNuevo.trim();
            String cliente = clienteDe(correo, acceso);
            Map<String, Object> cuerpo = new LinkedHashMap<>();
            cuerpo.put("token", token);
            Respuesta r = enviarJson("/v1/customers/" + cliente + "/cards", acceso, null, cuerpo);
            String tarjeta = r.cuerpo().path("id").asText("");
            if (r.estado() / 100 != 2 || tarjeta.isEmpty()) {
                log.warn("No se pudo guardar la tarjeta en la cuenta del proveedor {}: {}", proveedorId,
                        mensajeDe(r.cuerpo(), "sin detalle"));
                return;
            }
            String ultimos4 = r.cuerpo().path("last_four_digits").asText("");
            if (!ultimos4.isEmpty() && !ultimos4.equals(metodo.getUltimos4())) {
                log.warn("La tarjeta ingresada no coincide con la registrada; no se guarda para el proveedor {}", proveedorId);
                return;
            }
            vinculos.save(new ProveedorTarjeta(proveedorId, metodo.getId(), cliente, tarjeta));
        } catch (RuntimeException e) {
            log.warn("No se pudo guardar la tarjeta para el proveedor {}: {}", proveedorId, e.getMessage());
        }
    }

    private Respuesta pagar(String acceso, String token, MetodoPago metodo, BigDecimal monto, String descripcion,
                            String clave, String cliente, String correo, PagoProveedorService.PrimerCobro datos) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("transaction_amount", monto);
        cuerpo.put("token", token);
        cuerpo.put("description", recortar(descripcion, 200));
        cuerpo.put("installments", 1);
        cuerpo.put("payment_method_id", metodo.getMpMetodo());
        String emisor = metodo.getMpEmisor();
        if (emisor != null && !emisor.isBlank()) {
            cuerpo.put("issuer_id", emisor);
        }
        Map<String, Object> pagador = new LinkedHashMap<>();
        if (cliente != null) {
            pagador.put("type", "customer");
            pagador.put("id", cliente);
        } else {
            pagador.put("email", correo);
            if (datos != null && notBlank(datos.documento())) {
                Map<String, Object> identificacion = new LinkedHashMap<>();
                identificacion.put("type", notBlank(datos.documentoTipo()) ? datos.documentoTipo() : "DNI");
                identificacion.put("number", datos.documento().trim());
                pagador.put("identification", identificacion);
            }
            if (datos != null && notBlank(datos.titular())) {
                String[] partes = datos.titular().trim().split("\\s+", 2);
                pagador.put("first_name", recortar(partes[0], 60));
                if (partes.length > 1) {
                    pagador.put("last_name", recortar(partes[1], 60));
                }
            }
        }
        cuerpo.put("payer", pagador);
        cuerpo.put("external_reference", clave);
        Map<String, Object> articulo = new LinkedHashMap<>();
        articulo.put("id", "deuda");
        articulo.put("title", recortar(descripcion, 100));
        articulo.put("quantity", 1);
        articulo.put("unit_price", monto);
        Map<String, Object> adicional = new LinkedHashMap<>();
        adicional.put("items", java.util.List.of(articulo));
        cuerpo.put("additional_info", adicional);
        String dispositivo = datos == null ? null : datos.dispositivo();
        return enviarJson("/v1/payments", acceso, clave, cuerpo, notBlank(dispositivo) ? dispositivo.trim() : null);
    }

    private String nuevoToken(String tarjeta, String bearer) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("card_id", tarjeta);
        Respuesta r = enviarJson("/v1/card_tokens", bearer, null, cuerpo);
        String token = r.cuerpo().path("id").asText("");
        if (r.estado() / 100 != 2 || token.isEmpty()) {
            log.warn("Mercado Pago no preparó la tarjeta guardada: {}", mensajeDe(r.cuerpo(), "sin detalle"));
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY,
                    mensajeDe(r.cuerpo(), "Mercado Pago no pudo preparar la tarjeta guardada"));
        }
        return token;
    }

    private String clienteDe(String correo, String bearer) {
        Respuesta existente = enviarJson("/v1/customers/search?email=" + codificar(correo), bearer, null, null);
        String id = existente.cuerpo().path("results").path(0).path("id").asText("");
        if (existente.estado() / 100 == 2 && !id.isEmpty()) {
            return id;
        }
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("email", correo);
        Respuesta creado = enviarJson("/v1/customers", bearer, null, cuerpo);
        String nuevo = creado.cuerpo().path("id").asText("");
        if (creado.estado() / 100 != 2 || nuevo.isEmpty()) {
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY,
                    mensajeDe(creado.cuerpo(), "No se pudo registrar al titular de la tarjeta"));
        }
        return nuevo;
    }

    private String accesoDelProveedor(Long proveedorId) {
        ProveedorMp conexion = conexiones.findById(proveedorId).orElseThrow(() ->
                new NegocioException(HttpStatus.CONFLICT, "El proveedor aún no conectó su Mercado Pago"));
        if (conexion.getExpiraEn().isAfter(OffsetDateTime.now().plusDays(7))) {
            return conexion.getAccessToken();
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", conexion.getRefreshToken());
        try {
            Respuesta r = enviarForm("/oauth/token", form);
            guardarConexion(proveedorId, r);
            return conexiones.findById(proveedorId).orElse(conexion).getAccessToken();
        } catch (NegocioException e) {
            if (conexion.getExpiraEn().isAfter(OffsetDateTime.now())) {
                return conexion.getAccessToken();
            }
            throw new NegocioException(HttpStatus.CONFLICT,
                    "La conexión del proveedor con Mercado Pago venció. Envíale un enlace nuevo desde Proveedores");
        }
    }

    private void guardarConexion(Long proveedorId, Respuesta r) {
        JsonNode c = r.cuerpo();
        String acceso = c.path("access_token").asText("");
        String renovacion = c.path("refresh_token").asText("");
        if (r.estado() / 100 != 2 || acceso.isEmpty() || renovacion.isEmpty()) {
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY, mensajeDe(c, "Mercado Pago no aceptó la conexión"));
        }
        String usuario = recortar(c.path("user_id").asText(""), 30);
        OffsetDateTime vence = OffsetDateTime.now().plusSeconds(c.path("expires_in").asLong(CADUCIDAD_POR_DEFECTO_SEGUNDOS));
        ProveedorMp conexion = conexiones.findById(proveedorId).orElse(null);
        if (conexion == null) {
            conexion = new ProveedorMp(proveedorId, usuario, acceso, renovacion, vence);
        } else {
            conexion.actualizar(usuario, acceso, renovacion, vence);
        }
        conexiones.save(conexion);
    }

    private void exigirHabilitado() {
        if (!habilitado) {
            throw new NegocioException(HttpStatus.CONFLICT, "Mercado Pago no está activado en el servidor");
        }
    }

    private String firmar(Long proveedorId) {
        long vence = Instant.now().getEpochSecond() + VALIDEZ_ENLACE_SEGUNDOS;
        String carga = proveedorId + "." + vence;
        return carga + "." + hmac(carga);
    }

    private Long proveedorDe(String state) {
        String[] partes = state == null ? new String[0] : state.split("\\.");
        if (partes.length != 3) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "El enlace no es válido");
        }
        String carga = partes[0] + "." + partes[1];
        byte[] esperado = hmac(carga).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(esperado, partes[2].getBytes(StandardCharsets.UTF_8))) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "El enlace no es válido");
        }
        try {
            long vence = Long.parseLong(partes[1]);
            if (vence < Instant.now().getEpochSecond()) {
                throw new NegocioException(HttpStatus.BAD_REQUEST, "El enlace venció. Pide uno nuevo");
            }
            return Long.parseLong(partes[0]);
        } catch (NumberFormatException e) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "El enlace no es válido");
        }
    }

    private String hmac(String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clientSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo firmar el enlace", e);
        }
    }

    private Respuesta enviarJson(String ruta, String bearer, String clave, Object cuerpo) {
        return enviarJson(ruta, bearer, clave, cuerpo, null);
    }

    private static boolean notBlank(String t) {
        return t != null && !t.isBlank();
    }

    private Respuesta enviarJson(String ruta, String bearer, String clave, Object cuerpo, String dispositivo) {
        try {
            HttpRequest.Builder peticion = HttpRequest.newBuilder(URI.create(API + ruta))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + bearer)
                    .header("Accept", "application/json");
            if (clave != null) {
                peticion.header("X-Idempotency-Key", clave);
            }
            if (dispositivo != null) {
                peticion.header("X-meli-session-id", dispositivo);
            }
            if (cuerpo == null) {
                peticion.GET();
            } else {
                peticion.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(cuerpo)));
            }
            return ejecutar(peticion.build());
        } catch (IOException e) {
            throw new NegocioException(HttpStatus.BAD_GATEWAY, "No se pudo preparar la petición a Mercado Pago");
        }
    }

    private Respuesta enviarForm(String ruta, Map<String, String> campos) {
        StringBuilder texto = new StringBuilder();
        for (Map.Entry<String, String> campo : campos.entrySet()) {
            if (texto.length() > 0) {
                texto.append('&');
            }
            texto.append(codificar(campo.getKey())).append('=').append(codificar(campo.getValue()));
        }
        HttpRequest peticion = HttpRequest.newBuilder(URI.create(API + ruta))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(texto.toString()))
                .build();
        return ejecutar(peticion);
    }

    private Respuesta ejecutar(HttpRequest peticion) {
        try {
            HttpResponse<String> respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofString());
            String texto = respuesta.body();
            JsonNode nodo = texto == null || texto.isBlank() ? json.createObjectNode() : json.readTree(texto);
            return new Respuesta(respuesta.statusCode(), nodo);
        } catch (ConnectException | UnknownHostException | HttpConnectTimeoutException e) {
            log.warn("No se pudo conectar con Mercado Pago: {}", e.getMessage());
            throw new NegocioException(HttpStatus.BAD_GATEWAY, "No se pudo conectar con Mercado Pago. No se cobró nada");
        } catch (IOException e) {
            log.warn("La respuesta de Mercado Pago no llegó completa: {}", e.getMessage());
            throw new NegocioException(HttpStatus.GATEWAY_TIMEOUT,
                    "No se pudo confirmar la respuesta de Mercado Pago. Revisa tu panel antes de reintentar");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NegocioException(HttpStatus.GATEWAY_TIMEOUT, "La operación se interrumpió. Revisa tu panel de Mercado Pago antes de reintentar");
        }
    }

    private static String mensajeDe(JsonNode cuerpo, String defecto) {
        String mensaje = cuerpo.path("message").asText("");
        String causa = cuerpo.path("cause").path(0).path("description").asText("");
        if (mensaje.isBlank() && causa.isBlank()) {
            String error = cuerpo.path("error_description").asText("");
            return error.isBlank() ? defecto : error;
        }
        if (mensaje.isBlank()) {
            return causa;
        }
        return causa.isBlank() || causa.equals(mensaje) ? mensaje : mensaje + " (" + causa + ")";
    }

    private static String detalle(String codigo) {
        return switch (codigo) {
            case "cc_rejected_insufficient_amount" -> "La tarjeta no tiene fondos suficientes";
            case "cc_rejected_bad_filled_security_code" -> "Código de seguridad inválido";
            case "cc_rejected_bad_filled_date" -> "Fecha de vencimiento inválida";
            case "cc_rejected_call_for_authorize" -> "El banco pide autorizar el pago por teléfono";
            case "cc_rejected_card_disabled" -> "La tarjeta está desactivada";
            case "cc_rejected_high_risk" -> "Mercado Pago rechazó el pago por seguridad";
            case "cc_rejected_max_attempts" -> "Se superó el máximo de intentos";
            case "cc_rejected_duplicated_payment" -> "Pago duplicado";
            case "" -> "Mercado Pago no aprobó el cobro";
            default -> "Mercado Pago no aprobó el cobro (" + codigo + ")";
        };
    }

    private static String limpio(String valor) {
        return valor == null ? "" : valor.trim();
    }

    private static String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }

    private static String recortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    public record TarjetaGuardada(String cliente, String tarjeta, String ultimos4, String marca, String tipo,
                                  String metodo, String emisor) { }

    private record Respuesta(int estado, JsonNode cuerpo) { }
}
