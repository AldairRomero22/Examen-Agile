package pe.castillo.pago;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.castillo.config.NegocioException;
import pe.castillo.config.Reglas;
import pe.castillo.config.ValidacionException;

@Service
public class ProveedorService {

    private final ProveedorRepository proveedores;
    private final ProveedorMpRepository conexionesMp;

    public ProveedorService(ProveedorRepository proveedores, ProveedorMpRepository conexionesMp) {
        this.proveedores = proveedores;
        this.conexionesMp = conexionesMp;
    }

    @Transactional(readOnly = true)
    public List<Vista> listar() {
        return proveedores.findByActivoTrueOrderByNombreAsc().stream()
                .map(p -> Vista.de(p, conexionesMp.existsById(p.getId()))).toList();
    }

    @Transactional
    public Vista crear(NuevoProveedor f, Long usuarioId) {
        Map<String, String> errores = new LinkedHashMap<>();
        ValidacionException.agregar(errores, "nombre", Reglas.nombre(f.nombre()));
        ValidacionException.agregar(errores, "documento", Reglas.documento(f.documento()));
        ValidacionException.agregar(errores, "banco", Reglas.banco(f.banco()));
        ValidacionException.agregar(errores, "cci",
                f.cci() != null && f.cci().trim().matches("\\d{20}") ? null : "El CCI tiene 20 dígitos, solo números");
        ValidacionException.lanzarSiHay(errores);

        String documento = f.documento().trim();
        if (proveedores.existsByDocumentoAndActivoTrue(documento)) {
            throw new NegocioException(HttpStatus.CONFLICT, "Ya hay un proveedor con ese RUC o DNI", "documento");
        }
        Proveedor nuevo = new Proveedor(f.nombre().trim().replaceAll("\\s+", " "), documento,
                f.banco().trim().replaceAll("\\s+", " "), f.cci().trim(), usuarioId);
        return Vista.de(proveedores.save(nuevo), false);
    }

    @Transactional
    public void desactivar(Long id) {
        Proveedor proveedor = proveedores.findByIdAndActivoTrue(id)
                .orElseThrow(() -> new NegocioException(HttpStatus.NOT_FOUND, "Proveedor no encontrado"));
        proveedor.desactivar();
        proveedores.save(proveedor);
    }

    public record NuevoProveedor(String nombre, String documento, String banco, String cci) { }

    public record Vista(Long id, String nombre, String documento, String banco, String cci, OffsetDateTime creadoEn,
                        boolean mpConectado) {

        static Vista de(Proveedor p, boolean mpConectado) {
            return new Vista(p.getId(), p.getNombre(), p.getDocumento(), p.getBanco(), p.getCci(), p.getCreadoEn(),
                    mpConectado);
        }
    }
}
