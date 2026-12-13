package pe.castillo.pago;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.castillo.usuario.UsuarioRepository;

@RestController
@RequestMapping("/api/pagos-proveedor")
public class PagoProveedorController {

    private final PagoProveedorService servicio;
    private final UsuarioRepository usuarios;

    public PagoProveedorController(PagoProveedorService servicio, UsuarioRepository usuarios) {
        this.servicio = servicio;
        this.usuarios = usuarios;
    }

    @GetMapping("/{obligacionId}/previa")
    public PagoProveedorService.Previa previa(@PathVariable Long obligacionId) {
        return servicio.previa(obligacionId);
    }

    @PostMapping("/{obligacionId}")
    public PagoProveedorService.Vista pagar(@PathVariable Long obligacionId, Authentication auth) {
        Long usuarioId = usuarios.findByCorreoIgnoreCase(auth.getName()).orElseThrow().getId();
        return servicio.pagar(obligacionId, usuarioId);
    }

    @GetMapping("/{obligacionId}")
    public ResponseEntity<PagoProveedorService.Vista> consultar(@PathVariable Long obligacionId) {
        return servicio.consultar(obligacionId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/abonos/{pagoId}")
    public PagoProveedorService.Vista abonar(@PathVariable Long pagoId) {
        return servicio.marcarAbonado(pagoId);
    }
}
