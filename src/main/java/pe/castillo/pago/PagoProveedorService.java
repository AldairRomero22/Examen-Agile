package pe.castillo.pago;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import pe.castillo.config.Fechas;
import pe.castillo.config.NegocioException;
import pe.castillo.obligacion.EstadoMostrado;
import pe.castillo.obligacion.MoraService;
import pe.castillo.obligacion.Obligacion;
import pe.castillo.obligacion.ObligacionRepository;

@Service
public class PagoProveedorService {

    private static final Logger log = LoggerFactory.getLogger(PagoProveedorService.class);
    private static final String CATEGORIA = "Proveedores";
    private static final List<String> PAGABLES = List.of("PENDIENTE", "OBSERVADO");

    private final ObligacionRepository obligaciones;
    private final MetodoPagoRepository metodos;
    private final ProveedorRepository proveedores;
    private final PagoTarjetaRepository pagos;
    private final PasarelaPago pasarela;
    private final MercadoPagoService mercadoPago;
    private final MoraService moras;
    private final TransactionTemplate transaccion;

    public PagoProveedorService(ObligacionRepository obligaciones, MetodoPagoRepository metodos,
                                ProveedorRepository proveedores, PagoTarjetaRepository pagos,
                                PasarelaPago pasarela, MercadoPagoService mercadoPago,
                                MoraService moras, PlatformTransactionManager gestor) {
        this.obligaciones = obligaciones;
        this.metodos = metodos;
        this.proveedores = proveedores;
        this.pagos = pagos;
        this.pasarela = pasarela;
        this.mercadoPago = mercadoPago;
        this.moras = moras;
        this.transaccion = new TransactionTemplate(gestor);
    }

    /** Tarjetas con las que se puede pagar: con Mercado Pago activo solo sirven las registradas en Mercado Pago. */
    @Transactional(readOnly = true)
    public List<TarjetaOpcion> tarjetas() {
        return disponibles().stream()
                .map(m -> new TarjetaOpcion(m.getId(), m.getAlias(), etiquetaTarjeta(m), m.isPredeterminado()))
                .toList();
    }

    public Previa previa(Long obligacionId, Long metodoId) {
        Contexto c = contexto(obligacionId, metodoId);
        return new Previa(c.obligacion().getId(), c.total(), etiquetaTarjeta(c.metodo()),
                c.proveedor().getNombre(), c.proveedor().getBanco(), enmascarar(c.proveedor().getCci()),
                esMercadoPago(c.metodo()) ? "mercadopago" : pasarela.nombre(),
                esMercadoPago(c.metodo()) && !mercadoPago.tarjetaVinculada(c.proveedor().getId(), c.metodo().getId()),
                esMercadoPago(c.metodo()) ? mercadoPago.clavePublica() : null,
                c.obligacion().getMonto(), c.mora());
    }

    public Vista pagar(Long obligacionId, Long usuarioId, Long metodoId, PrimerCobro primero) {
        Contexto c = contexto(obligacionId, metodoId);
        Obligacion deuda = c.obligacion();

        PagoTarjeta registro;
        try {
            PagoTarjeta nuevo = new PagoTarjeta(deuda.getId(), c.metodo().getId(), c.total(),
                    c.proveedor().getNombre(), c.proveedor().getDocumento(), c.proveedor().getBanco(),
                    c.proveedor().getCci(), usuarioId);
            nuevo.incluirMora(c.mora());
            registro = pagos.saveAndFlush(nuevo);
        } catch (DataIntegrityViolationException e) {
            throw new NegocioException(HttpStatus.CONFLICT, "Este pago ya se está procesando o ya fue pagado");
        }

        PasarelaPago.Cargo cargo;
        try {
            String descripcion = "Castillo - " + deuda.getConcepto();
            String referencia = "pago-" + registro.getId();
            cargo = esMercadoPago(c.metodo())
                    ? mercadoPago.cobrar(c.metodo(), c.proveedor().getId(), c.total(), descripcion, referencia, primero)
                    : pasarela.cobrar(c.metodo().getReferencia(), c.metodo().getCorreo(), c.total(),
                            descripcion, referencia);
        } catch (NegocioException e) {
            if (e.getEstado() != HttpStatus.GATEWAY_TIMEOUT) {
                registro.rechazar(e.getMessage());
                pagos.save(registro);
            }
            throw e;
        }

        if (!cargo.aprobado()) {
            registro.rechazar(cargo.mensaje());
            pagos.save(registro);
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY, "El cobro fue rechazado: " + cargo.mensaje());
        }

        registro.aprobar(cargo.id());
        try {
            transaccion.executeWithoutResult(estado -> {
                pagos.save(registro);
                Obligacion fresca = obligaciones.findByIdAndActivoTrue(obligacionId).orElseThrow();
                fresca.marcarPagado("AUTOMATICA", OffsetDateTime.now(Fechas.LIMA));
                obligaciones.save(fresca);
            });
        } catch (RuntimeException e) {
            log.error("Se cobró el cargo {} pero no se pudo registrar el pago de la obligación {}", cargo.id(), obligacionId, e);
            throw new NegocioException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "El cobro se realizó (cargo " + cargo.id() + ") pero no se pudo registrar. Avisa al administrador antes de reintentar");
        }
        return Vista.de(registro, etiquetaTarjeta(c.metodo()));
    }

    @Transactional(readOnly = true)
    public Optional<Vista> consultar(Long obligacionId) {
        return pagos.findFirstByObligacionIdAndEstadoOrderByIdDesc(obligacionId, "APROBADO")
                .map(p -> Vista.de(p, metodos.findById(p.getMetodoPagoId()).map(PagoProveedorService::etiquetaTarjeta).orElse("—")));
    }

    @Transactional
    public Vista marcarAbonado(Long pagoId) {
        PagoTarjeta pago = pagos.findById(pagoId)
                .filter(p -> "APROBADO".equals(p.getEstado()))
                .orElseThrow(() -> new NegocioException(HttpStatus.NOT_FOUND, "Pago no encontrado"));
        pago.marcarAbonado();
        pagos.save(pago);
        return Vista.de(pago, metodos.findById(pago.getMetodoPagoId()).map(PagoProveedorService::etiquetaTarjeta).orElse("—"));
    }

    private Contexto contexto(Long obligacionId, Long metodoId) {
        Obligacion o = obligaciones.findByIdAndActivoTrue(obligacionId)
                .orElseThrow(() -> new NegocioException(HttpStatus.NOT_FOUND, "Pago no encontrado"));
        if (!CATEGORIA.equalsIgnoreCase(o.getCategoria().getNombre())) {
            throw new NegocioException(HttpStatus.CONFLICT, "Solo las deudas de proveedores se pagan con tarjeta");
        }
        if ("PAGADO".equals(o.getEstadoPago())) {
            throw new NegocioException(HttpStatus.CONFLICT, "Este pago ya está pagado");
        }
        if (o.isEnEspera()) {
            throw new NegocioException(HttpStatus.CONFLICT, "Este pago está en espera");
        }
        if (!PAGABLES.contains(o.getEstadoPago())) {
            throw new NegocioException(HttpStatus.CONFLICT, "Este pago ya se está verificando");
        }
        MetodoPago metodo = elegirMetodo(metodoId);
        String documento = o.getBeneficiarioDocumento();
        Proveedor proveedor = documento == null ? null : proveedores.findByDocumentoAndActivoTrue(documento).orElse(null);
        if (proveedor == null) {
            throw new NegocioException(HttpStatus.CONFLICT, "«" + o.getBeneficiarioNombre()
                    + "» no tiene cuenta bancaria registrada. El asistente debe agregarlo en Proveedores");
        }
        if (esMercadoPago(metodo)) {
            if (!mercadoPago.habilitado()) {
                throw new NegocioException(HttpStatus.CONFLICT, "Mercado Pago no está activado en el servidor");
            }
            if (!mercadoPago.conectado(proveedor.getId())) {
                throw new NegocioException(HttpStatus.CONFLICT, "«" + proveedor.getNombre()
                        + "» aún no conectó su Mercado Pago. En Proveedores, copia su enlace y envíaselo");
            }
        }
        // Si la deuda ya venció, se cobra el monto más la mora estimada hasta hoy
        LocalDate hoy = Fechas.hoy();
        BigDecimal mora = EstadoMostrado.de(o, hoy) == EstadoMostrado.VENCIDO
                ? moras.mora(o.getMonto(), o.getFechaVencimiento(), hoy) : BigDecimal.ZERO;
        return new Contexto(o, metodo, proveedor, mora);
    }

    private List<MetodoPago> disponibles() {
        return metodos.findByActivoTrueOrderByPredeterminadoDescIdAsc().stream()
                .filter(m -> mercadoPago.habilitado() == esMercadoPago(m))
                .toList();
    }

    private MetodoPago elegirMetodo(Long metodoId) {
        if (metodoId != null) {
            MetodoPago elegido = metodos.findByIdAndActivoTrue(metodoId)
                    .orElseThrow(() -> new NegocioException(HttpStatus.NOT_FOUND, "Tarjeta no encontrada"));
            if (mercadoPago.habilitado() != esMercadoPago(elegido)) {
                throw new NegocioException(HttpStatus.CONFLICT,
                        "Esa tarjeta no sirve con la pasarela activa. Elige otra tarjeta de la lista");
            }
            return elegido;
        }
        return disponibles().stream().findFirst().orElseThrow(() -> new NegocioException(HttpStatus.CONFLICT,
                "El gerente aún no registró una tarjeta de pago"));
    }

    private static boolean esMercadoPago(MetodoPago metodo) {
        return metodo.getMpCliente() != null && !metodo.getMpCliente().isBlank();
    }

    private static String etiquetaTarjeta(MetodoPago m) {
        return m.getMarca() + " •••• " + m.getUltimos4();
    }

    private static String enmascarar(String cci) {
        return "•••• " + cci.substring(cci.length() - 4);
    }

    private record Contexto(Obligacion obligacion, MetodoPago metodo, Proveedor proveedor, BigDecimal mora) {
        BigDecimal total() {
            return obligacion.getMonto().add(mora);
        }
    }

    public record TarjetaOpcion(Long id, String alias, String etiqueta, boolean predeterminada) { }

    public record Previa(Long obligacionId, BigDecimal monto, String tarjeta, String proveedor, String banco,
                         String cci, String pasarela, boolean pedirTarjeta, String clavePublica,
                         BigDecimal capital, BigDecimal mora) { }

    /** Datos del formulario seguro de Mercado Pago, solo para el primer cobro a un proveedor. */
    public record PrimerCobro(String token, String correo, String dispositivo, String documentoTipo,
                              String documento, String titular) { }

    public record Vista(Long id, Long obligacionId, BigDecimal monto, String cargo, String tarjeta, String proveedor,
                        String documento, String banco, String cci, String abono, String abonoEtiqueta,
                        OffsetDateTime creadoEn, BigDecimal mora) {

        static Vista de(PagoTarjeta p, String tarjeta) {
            return new Vista(p.getId(), p.getObligacionId(), p.getMonto(), p.getCargoRef(), tarjeta,
                    p.getDestinoNombre(), p.getDestinoDocumento(), p.getDestinoBanco(), p.getDestinoCci(),
                    p.getAbono(), "ABONADO".equals(p.getAbono()) ? "Abonado" : "Por abonar", p.getCreadoEn(), p.getMora());
        }
    }
}
