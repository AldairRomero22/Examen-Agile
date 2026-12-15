package pe.castillo.pago;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.castillo.config.NegocioException;

@RestController
public class MercadoPagoController {

    private final MercadoPagoService mercadoPago;
    private final ProveedorRepository proveedores;

    public MercadoPagoController(MercadoPagoService mercadoPago, ProveedorRepository proveedores) {
        this.mercadoPago = mercadoPago;
        this.proveedores = proveedores;
    }

    /** Solo el asistente: genera el enlace que se le envía al proveedor. */
    @GetMapping("/api/proveedores/{id}/mp/enlace")
    public Map<String, String> enlace(@PathVariable Long id) {
        Proveedor proveedor = proveedores.findByIdAndActivoTrue(id)
                .orElseThrow(() -> new NegocioException(HttpStatus.NOT_FOUND, "Proveedor no encontrado"));
        return Map.of("url", mercadoPago.enlaceAutorizacion(proveedor.getId()));
    }

    /** Pública: a esta dirección vuelve Mercado Pago cuando el proveedor autoriza. La firma del "state" la protege. */
    @GetMapping(value = "/oauth/mercadopago", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> retorno(@RequestParam(required = false) String code,
                                          @RequestParam(required = false) String state,
                                          @RequestParam(required = false) String error) {
        if (error != null && !error.isBlank()) {
            return pagina(HttpStatus.OK, false, "No se autorizó la conexión. Puedes cerrar esta ventana y pedir un enlace nuevo.");
        }
        try {
            mercadoPago.conectar(code, state);
            return pagina(HttpStatus.OK, true, "Listo: tu cuenta de Mercado Pago quedó conectada. Ya puedes cerrar esta ventana.");
        } catch (NegocioException e) {
            return pagina(HttpStatus.BAD_REQUEST, false, e.getMessage());
        }
    }

    private static ResponseEntity<String> pagina(HttpStatus estado, boolean ok, String mensaje) {
        String titulo = ok ? "Cuenta conectada" : "No se pudo conectar";
        String html = "<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<title>Castillo · " + titulo + "</title>"
                + "<style>body{font-family:system-ui,sans-serif;display:flex;min-height:100vh;align-items:center;"
                + "justify-content:center;margin:0;background:#f5f6f8;color:#1c2330}"
                + "main{background:#fff;border-radius:12px;padding:32px;max-width:420px;box-shadow:0 2px 12px rgba(0,0,0,.08)}"
                + "h1{font-size:1.3rem;margin:0 0 12px}p{margin:0;line-height:1.5}</style></head><body><main>"
                + "<h1>" + titulo + "</h1><p>" + escapar(mensaje) + "</p></main></body></html>";
        return ResponseEntity.status(estado).contentType(MediaType.TEXT_HTML).body(html);
    }

    private static String escapar(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
