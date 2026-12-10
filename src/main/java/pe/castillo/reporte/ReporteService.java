package pe.castillo.reporte;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import pe.castillo.config.Empresa;
import pe.castillo.config.Fechas;
import pe.castillo.config.NegocioException;
import pe.castillo.obligacion.ObligacionRepository;
import pe.castillo.obligacion.ObligacionResumen;

@Service
public class ReporteService {

    private static final Logger log = LoggerFactory.getLogger(ReporteService.class);
    private static final int HORA_ENVIO = 8;

    private final ObligacionRepository obligaciones;
    private final ReporteEnvioRepository envios;
    private final CorreoBrevo correo;
    private final Empresa empresa;
    private final String destino;

    public ReporteService(ObligacionRepository obligaciones, ReporteEnvioRepository envios, CorreoBrevo correo,
                          Empresa empresa, @Value("${castillo.reporte.destino:}") String destino) {
        this.obligaciones = obligaciones;
        this.envios = envios;
        this.correo = correo;
        this.empresa = empresa;
        this.destino = destino == null ? "" : destino.trim();
    }

    @Transactional(readOnly = true)
    public List<ObligacionResumen> deudasDelMes(YearMonth mes) {
        LocalDate hoy = Fechas.hoy();
        return obligaciones
                .findByActivoTrueAndFechaVencimientoBetweenOrderByFechaVencimientoAscIdAsc(mes.atDay(1), mes.atEndOfMonth())
                .stream()
                .map(o -> ObligacionResumen.de(o, hoy))
                .toList();
    }

    private BigDecimal totalDe(YearMonth mes) {
        return deudasDelMes(mes).stream().map(ObligacionResumen::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public byte[] generarPdf(YearMonth mes) {
        return ReportePdf.generar(empresa.nombre(), mes, deudasDelMes(mes), totalDe(mes.minusMonths(1)),
                LocalDateTime.now(Fechas.LIMA));
    }

    public String enviar(YearMonth mes, boolean manual) {
        if (destino.isEmpty()) {
            throw new NegocioException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Falta configurar el correo que recibe el reporte (REPORTE_DESTINO)");
        }
        List<ObligacionResumen> filas = deudasDelMes(mes);
        if (filas.isEmpty()) {
            throw new NegocioException(HttpStatus.CONFLICT,
                    "No hay deudas con vencimiento en " + ReportePdf.nombreMes(mes) + ": no se envía ningún reporte");
        }
        byte[] pdf = ReportePdf.generar(empresa.nombre(), mes, filas, totalDe(mes.minusMonths(1)),
                LocalDateTime.now(Fechas.LIMA));
        BigDecimal total = filas.stream().map(ObligacionResumen::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
        String nombreMes = ReportePdf.nombreMes(mes);
        String html = "<p>Hola,</p><p>Adjuntamos el reporte de deudas de <strong>" + nombreMes + "</strong> de "
                + HtmlUtils.htmlEscape(empresa.nombre()) + ".</p><p>" + filas.size()
                + (filas.size() == 1 ? " deuda" : " deudas") + ", por un total de " + ReportePdf.soles(total)
                + ".</p><p>Este mensaje lo envía el sistema Castillo.</p>";
        correo.enviar(destino, "Reporte de deudas de " + nombreMes, html, "reporte-" + mes + ".pdf", pdf);
        envios.save(new ReporteEnvio(mes.toString(), destino, manual));
        return destino;
    }

    @Scheduled(cron = "0 0 * * * *", zone = "America/Lima")
    public void enviarAutomatico() {
        if (!correo.disponible() || destino.isEmpty()) {
            return;
        }
        if (LocalTime.now(Fechas.LIMA).getHour() < HORA_ENVIO) {
            return;
        }
        YearMonth mes = YearMonth.from(Fechas.hoy()).minusMonths(1);
        if (envios.existsByMes(mes.toString())) {
            return;
        }
        if (deudasDelMes(mes).isEmpty()) {
            return;
        }
        try {
            enviar(mes, false);
            log.info("Reporte de {} enviado", mes);
        } catch (RuntimeException e) {
            log.warn("No se pudo enviar el reporte de {}: {}", mes, e.getMessage());
        }
    }
}
