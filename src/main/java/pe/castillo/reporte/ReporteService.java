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
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import pe.castillo.config.Empresa;
import pe.castillo.config.Fechas;
import pe.castillo.config.NegocioException;
import pe.castillo.obligacion.MoraService;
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
    private final MoraService moras;

    public ReporteService(ObligacionRepository obligaciones, ReporteEnvioRepository envios, CorreoBrevo correo,
                          Empresa empresa, @Value("${castillo.reporte.destino:}") String destino, MoraService moras) {
        this.obligaciones = obligaciones;
        this.envios = envios;
        this.correo = correo;
        this.empresa = empresa;
        this.destino = destino == null ? "" : destino.trim();
        this.moras = moras;
    }

    @Transactional(readOnly = true)
    public List<ObligacionResumen> deudasDelMes(YearMonth mes) {
        LocalDate hoy = Fechas.hoy();
        return obligaciones
                .findByActivoTrueAndFechaVencimientoBetweenOrderByFechaVencimientoAscIdAsc(mes.atDay(1), mes.atEndOfMonth())
                .stream()
                .map(o -> ObligacionResumen.de(o, hoy, moras))
                .toList();
    }

    /** Frase para el correo: la mora estimada y el total con mora, o nada si no hay deudas con mora. */
    private static String frasesMora(List<ObligacionResumen> filas) {
        BigDecimal mora = filas.stream().map(ObligacionResumen::mora).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (mora.signum() <= 0) {
            return "";
        }
        BigDecimal conMora = filas.stream().map(ObligacionResumen::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return " Incluye una mora estimada de " + ReportePdf.soles(mora) + " por deudas vencidas: total con mora "
                + ReportePdf.soles(conMora) + ".";
    }

    private BigDecimal totalDe(YearMonth mes) {
        return deudasDelMes(mes).stream().map(ObligacionResumen::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public byte[] generarPdf(YearMonth mes) {
        return ReportePdf.generar(empresa.nombre(), mes, deudasDelMes(mes), totalDe(mes.minusMonths(1)),
                LocalDateTime.now(Fechas.LIMA));
    }

    /** Meses del periodo, del más antiguo al más reciente, terminando en "hasta". */
    private static List<YearMonth> mesesDe(YearMonth hasta, int meses) {
        List<YearMonth> lista = new java.util.ArrayList<>();
        for (int i = meses - 1; i >= 0; i--) {
            lista.add(hasta.minusMonths(i));
        }
        return lista;
    }

    /** Un solo PDF con el reporte de cada mes del periodo que tenga deudas. */
    public byte[] generarPdf(YearMonth hasta, int meses) {
        if (meses <= 1) {
            return generarPdf(hasta);
        }
        List<PDDocument> partes = new java.util.ArrayList<>();
        try (PDDocument destino = new PDDocument(); java.io.ByteArrayOutputStream salida = new java.io.ByteArrayOutputStream()) {
            PDFMergerUtility unir = new PDFMergerUtility();
            for (YearMonth m : mesesDe(hasta, meses)) {
                if (!deudasDelMes(m).isEmpty()) {
                    PDDocument parte = Loader.loadPDF(generarPdf(m));
                    partes.add(parte);
                    unir.appendDocument(destino, parte);
                }
            }
            if (partes.isEmpty()) {
                throw new NegocioException(HttpStatus.CONFLICT, "No hay deudas en ese periodo: no hay nada que enviar");
            }
            destino.save(salida);
            return salida.toByteArray();
        } catch (java.io.IOException e) {
            throw new NegocioException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo armar el reporte del periodo");
        } finally {
            for (PDDocument parte : partes) {
                try {
                    parte.close();
                } catch (java.io.IOException ignorada) {
                    // nada que hacer: el reporte ya se armó o falló antes
                }
            }
        }
    }

    /** Envía el reporte de uno o varios meses (terminando en "hasta") al correo fijo configurado. */
    public String enviar(YearMonth hasta, int meses, boolean manual) {
        if (meses <= 1) {
            return enviar(hasta, manual);
        }
        if (destino.isEmpty()) {
            throw new NegocioException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Falta configurar el correo que recibe el reporte (REPORTE_DESTINO)");
        }
        byte[] pdf = generarPdf(hasta, meses);
        YearMonth desde = hasta.minusMonths(meses - 1);
        int cantidad = 0;
        BigDecimal total = BigDecimal.ZERO;
        List<ObligacionResumen> todas = new java.util.ArrayList<>();
        for (YearMonth m : mesesDe(hasta, meses)) {
            List<ObligacionResumen> filas = deudasDelMes(m);
            todas.addAll(filas);
            cantidad += filas.size();
            total = total.add(filas.stream().map(ObligacionResumen::monto).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        String periodo = ReportePdf.nombreMes(desde) + " a " + ReportePdf.nombreMes(hasta);
        String html = "<p>Hola,</p><p>Adjuntamos el reporte de deudas de <strong>" + periodo + "</strong> de "
                + HtmlUtils.htmlEscape(empresa.nombre()) + ".</p><p>" + cantidad
                + (cantidad == 1 ? " deuda" : " deudas") + ", por un total de " + ReportePdf.soles(total)
                + "." + frasesMora(todas) + "</p><p>Este mensaje lo envía el sistema Castillo.</p>";
        correo.enviar(destino, "Reporte de deudas de " + periodo, html, "reporte-" + desde + "-a-" + hasta + ".pdf", pdf);
        return destino;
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
                + "." + frasesMora(filas) + "</p><p>Este mensaje lo envía el sistema Castillo.</p>";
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
