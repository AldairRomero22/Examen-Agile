package pe.castillo.demo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pe.castillo.categoria.Categoria;
import pe.castillo.categoria.CategoriaRepository;
import pe.castillo.config.Fechas;
import pe.castillo.obligacion.Obligacion;
import pe.castillo.obligacion.ObligacionRepository;
import pe.castillo.pago.MetodoPago;
import pe.castillo.pago.MetodoPagoRepository;
import pe.castillo.pago.Proveedor;
import pe.castillo.pago.ProveedorRepository;
import pe.castillo.usuario.UsuarioRepository;

@Component
@ConditionalOnProperty(name = "castillo.demo", havingValue = "true")
public class DatosDemo implements ApplicationRunner {

    private static final String MARCA = "Demo: ";
    private static final String RUC_DISTRIBUIDORA = "20123456786";
    private static final String RUC_GRAFICA = "20987654326";
    private static final String RUC_ELECTRICA = "20555555513";

    private final ObligacionRepository obligaciones;
    private final CategoriaRepository categorias;
    private final UsuarioRepository usuarios;
    private final ProveedorRepository proveedores;
    private final MetodoPagoRepository metodos;
    private final String correoAsistente;

    public DatosDemo(ObligacionRepository obligaciones, CategoriaRepository categorias, UsuarioRepository usuarios,
                     ProveedorRepository proveedores, MetodoPagoRepository metodos,
                     @Value("${castillo.asistente.correo}") String correoAsistente) {
        this.obligaciones = obligaciones;
        this.categorias = categorias;
        this.usuarios = usuarios;
        this.proveedores = proveedores;
        this.metodos = metodos;
        this.correoAsistente = correoAsistente;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        boolean cargado = obligaciones.findByActivoTrueOrderByFechaVencimientoAscIdAsc().stream()
                .anyMatch(o -> o.getConcepto().startsWith(MARCA));
        if (cargado) {
            return;
        }
        Long usuarioId = usuarios.findByCorreoIgnoreCase(correoAsistente).orElseThrow().getId();
        Categoria proveedor = categoria("Proveedores");
        Categoria servicios = categoria("Servicios");

        if (!proveedores.existsByDocumentoAndActivoTrue(RUC_DISTRIBUIDORA)) {
            proveedores.save(new Proveedor("Distribuidora Demo S.A.C.", RUC_DISTRIBUIDORA, "BCP", "00219300000000000011", usuarioId));
        }
        if (!proveedores.existsByDocumentoAndActivoTrue(RUC_GRAFICA)) {
            proveedores.save(new Proveedor("Servicios Gráficos Demo E.I.R.L.", RUC_GRAFICA, "BBVA", "01123400000000000052", usuarioId));
        }
        if (metodos.countByActivoTrue() == 0) {
            MetodoPago tarjeta = new MetodoPago("Tarjeta demo", "Crédito", "Visa", "4242", "crd_sim_demo", "demo@castillo.pe", usuarioId);
            tarjeta.marcarPredeterminado(true);
            metodos.save(tarjeta);
        }

        LocalDate hoy = Fechas.hoy();
        pendiente("Factura de insumos de oficina", proveedor, "Distribuidora Demo S.A.C.", RUC_DISTRIBUIDORA, "1280.50", hoy, usuarioId);
        pendiente("Pedido de materiales de limpieza", proveedor, "Distribuidora Demo S.A.C.", RUC_DISTRIBUIDORA, "540.00", hoy.plusDays(5), usuarioId);
        pendiente("Impresión de catálogos", proveedor, "Servicios Gráficos Demo E.I.R.L.", RUC_GRAFICA, "2150.00", hoy.minusDays(3), usuarioId);
        pendiente("Recibo de luz de la oficina", servicios, "Electro Demo S.A.", RUC_ELECTRICA, "389.90", hoy.plusDays(10), usuarioId);

        String[] montos = {"1890.00", "2430.75", "1675.20", "3120.00", "2210.40"};
        for (int i = 1; i <= montos.length; i++) {
            LocalDate vence = hoy.minusMonths(i).withDayOfMonth(15);
            Obligacion pagada = obligaciones.save(new Obligacion(MARCA + "Factura mensual de insumos", proveedor,
                    "Distribuidora Demo S.A.C.", RUC_DISTRIBUIDORA, new BigDecimal(montos[i - 1]), vence, null, usuarioId));
            pagada.marcarPagado("AUTOMATICA", vence.atTime(10, 0).atOffset(ZoneOffset.ofHours(-5)));
            obligaciones.save(pagada);
        }
    }

    private void pendiente(String concepto, Categoria categoria, String nombre, String documento, String monto,
                           LocalDate vence, Long usuarioId) {
        obligaciones.save(new Obligacion(MARCA + concepto, categoria, nombre, documento, new BigDecimal(monto),
                vence, null, usuarioId));
    }

    private Categoria categoria(String nombre) {
        return categorias.findByActivoTrueOrderByIdAsc().stream()
                .filter(c -> c.getNombre().equals(nombre))
                .findFirst()
                .orElseThrow();
    }
}
