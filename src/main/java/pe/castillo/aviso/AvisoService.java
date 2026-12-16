package pe.castillo.aviso;

import java.io.IOException;
import java.math.BigDecimal;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import pe.castillo.config.Fechas;
import pe.castillo.config.NegocioException;
import pe.castillo.obligacion.ObligacionRepository;
import pe.castillo.obligacion.ObligacionResumen;

@Service
public class AvisoService {

    private static final Logger log = LoggerFactory.getLogger(AvisoService.class);
    @org.springframework.beans.factory.annotation.Value("${castillo.avisos.hora-inicio:0}")
    private int horaInicio;
    @org.springframework.beans.factory.annotation.Value("${castillo.avisos.hora-fin:24}")
    private int horaFin;
    private static final int MAXIMO_INDIVIDUALES = 3;
    private static final Set<String> SIN_AVISO = Set.of("PAGADO", "EN_ESPERA", "EN_VERIFICACION");

    private final ObligacionRepository obligaciones;
    private final SuscripcionRepository suscripciones;
    private final AvisoEnvioRepository envios;
    private final WebPush push;
    private final ObjectMapper json;

    public AvisoService(ObligacionRepository obligaciones, SuscripcionRepository suscripciones,
                        AvisoEnvioRepository envios, WebPush push, ObjectMapper json) {
        this.obligaciones = obligaciones;
        this.suscripciones = suscripciones;
        this.envios = envios;
        this.push = push;
        this.json = json;
    }

    public String clavePublica() {
        return push.clave().getPublica();
    }

    public void suscribir(String endpoint, String p256dh, String auth) {
        if (vacio(endpoint) || vacio(p256dh) || vacio(auth) || !endpoint.startsWith("https://") || endpoint.length() > 2000) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "La suscripción no es válida");
        }
        Suscripcion existente = suscripciones.findByEndpoint(endpoint).orElse(null);
        if (existente == null) {
            suscripciones.save(new Suscripcion(endpoint, p256dh, auth));
        } else {
            existente.actualizar(p256dh, auth);
            suscripciones.save(existente);
        }
    }

    public int avisarAhora() {
        try {
            return avisarVencenHoy();
        } catch (RuntimeException e) {
            log.warn("No se pudieron enviar los avisos: {}", e.getMessage());
            return 0;
        }
    }

    @Scheduled(cron = "0 */10 * * * *", zone = "America/Lima")
    public void programado() {
        int hora = LocalTime.now(Fechas.LIMA).getHour();
        if (hora < horaInicio || hora >= horaFin) {
            return;
        }
        avisarAhora();
    }

    private int avisarVencenHoy() {
        List<Suscripcion> destinos = suscripciones.findAll();
        if (destinos.isEmpty()) {
            return 0;
        }
        LocalDate hoy = Fechas.hoy();
        List<ObligacionResumen> nuevas = obligaciones
                .findByActivoTrueAndFechaVencimientoBetweenOrderByFechaVencimientoAscIdAsc(hoy, hoy).stream()
                .map(o -> ObligacionResumen.de(o, hoy))
                .filter(o -> !SIN_AVISO.contains(o.estado()))
                .filter(o -> !envios.existsByObligacionIdAndDia(o.id(), hoy))
                .toList();
        if (nuevas.isEmpty()) {
            return 0;
        }
        boolean entregado = false;
        for (String mensaje : mensajes(nuevas)) {
            entregado |= enviarATodos(destinos, mensaje);
        }
        if (!entregado) {
            return 0;
        }
        envios.saveAll(nuevas.stream().map(o -> new AvisoEnvio(o.id(), hoy)).toList());
        log.info("Avisos enviados: {} deudas que vencen hoy", nuevas.size());
        return nuevas.size();
    }

    private List<String> mensajes(List<ObligacionResumen> nuevas) {
        if (nuevas.size() > MAXIMO_INDIVIDUALES) {
            BigDecimal total = nuevas.stream().map(ObligacionResumen::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
            return List.of(mensaje("Hoy vencen " + nuevas.size() + " deudas", "Total " + soles(total), "castillo-resumen"));
        }
        return nuevas.stream()
                .map(o -> mensaje("Hoy vence una deuda",
                        o.concepto() + " - " + o.beneficiario() + " - " + soles(o.monto()), "castillo-" + o.id()))
                .toList();
    }

    private String mensaje(String titulo, String cuerpo, String etiqueta) {
        try {
            return json.writeValueAsString(Map.of("titulo", titulo, "cuerpo", cuerpo, "tag", etiqueta, "url", "/pagos.html"));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean enviarATodos(List<Suscripcion> destinos, String mensaje) {
        boolean alguno = false;
        for (Suscripcion destino : destinos) {
            try {
                int estado = push.enviar(destino, mensaje);
                if (estado >= 200 && estado < 300) {
                    alguno = true;
                } else if (estado == 404 || estado == 410) {
                    suscripciones.delete(destino);
                } else {
                    log.warn("El servicio de avisos respondió {}", estado);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return alguno;
            } catch (IOException | GeneralSecurityException e) {
                log.warn("No se pudo enviar un aviso: {}", e.getMessage());
            }
        }
        return alguno;
    }

    private static String soles(BigDecimal valor) {
        return String.format(Locale.US, "S/ %,.2f", valor);
    }

    private static boolean vacio(String texto) {
        return texto == null || texto.isBlank();
    }
}
