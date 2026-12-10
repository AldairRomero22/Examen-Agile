package pe.castillo.reporte;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.castillo.config.Fechas;
import pe.castillo.config.NegocioException;

@RestController
@RequestMapping("/api/reportes")
public class ReporteController {

    private final ReporteService reportes;

    public ReporteController(ReporteService reportes) {
        this.reportes = reportes;
    }

    @GetMapping("/mensual.pdf")
    public ResponseEntity<byte[]> descargar(@RequestParam(required = false) String mes) {
        YearMonth elegido = mesDe(mes);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("reporte-" + elegido + ".pdf").build().toString())
                .body(reportes.generarPdf(elegido));
    }

    @PostMapping("/enviar")
    public Enviado enviar(@RequestParam(required = false) String mes) {
        YearMonth elegido = mesDe(mes);
        return new Enviado(elegido.toString(), reportes.enviar(elegido, true));
    }

    public record Enviado(String mes, String destino) { }

    private static YearMonth mesDe(String mes) {
        if (mes == null || mes.isBlank()) {
            return YearMonth.from(Fechas.hoy()).minusMonths(1);
        }
        try {
            return YearMonth.parse(mes);
        } catch (DateTimeParseException e) {
            throw new NegocioException(HttpStatus.BAD_REQUEST, "El mes no es válido");
        }
    }
}
