package pe.castillo.pago;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import pe.castillo.usuario.UsuarioRepository;

@RestController
@RequestMapping("/api/metodos-pago")
public class MetodoPagoController {

    private final MetodoPagoService servicio;
    private final UsuarioRepository usuarios;

    public MetodoPagoController(MetodoPagoService servicio, UsuarioRepository usuarios) {
        this.servicio = servicio;
        this.usuarios = usuarios;
    }

    @GetMapping
    public List<MetodoPagoService.Vista> listar() {
        return servicio.listar();
    }

    @GetMapping("/config")
    public MetodoPagoService.Config config() {
        return servicio.config();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MetodoPagoService.Vista crear(@RequestBody MetodoPagoService.NuevoMetodo form, Authentication auth) {
        Long usuarioId = usuarios.findByCorreoIgnoreCase(auth.getName()).orElseThrow().getId();
        return servicio.crear(form, usuarioId);
    }

    @PostMapping("/mp")
    @ResponseStatus(HttpStatus.CREATED)
    public MetodoPagoService.Vista crearMp(@RequestBody MetodoPagoService.NuevoMp form, Authentication auth) {
        Long usuarioId = usuarios.findByCorreoIgnoreCase(auth.getName()).orElseThrow().getId();
        return servicio.crearMp(form, usuarioId);
    }

    @PostMapping("/{id}/predeterminado")
    public MetodoPagoService.Vista predeterminar(@PathVariable Long id) {
        return servicio.predeterminar(id);
    }

    @PostMapping("/{id}/desactivar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void desactivar(@PathVariable Long id) {
        servicio.desactivar(id);
    }
}
