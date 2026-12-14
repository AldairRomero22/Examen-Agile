package pe.castillo.pago;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.castillo.config.NegocioException;
import pe.castillo.config.ValidacionException;

@Service
public class MetodoPagoService {

    private static final int MAXIMO = 5;
    private static final Pattern CORREO = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern MARCA = Pattern.compile("^[\\p{L}0-9 ]{2,20}$");

    private final MetodoPagoRepository metodos;
    private final PasarelaPago pasarela;
    private final MercadoPagoService mercadoPago;

    public MetodoPagoService(MetodoPagoRepository metodos, PasarelaPago pasarela, MercadoPagoService mercadoPago) {
        this.metodos = metodos;
        this.pasarela = pasarela;
        this.mercadoPago = mercadoPago;
    }

    @Transactional(readOnly = true)
    public List<Vista> listar() {
        return metodos.findByActivoTrueOrderByPredeterminadoDescIdAsc().stream().map(Vista::de).toList();
    }

    public Config config() {
        if (mercadoPago.habilitado()) {
            return new Config("mercadopago", mercadoPago.clavePublica());
        }
        return new Config(pasarela.nombre(), pasarela.clavePublica());
    }

    /** Registra una tarjeta en Mercado Pago: el token lo generó el formulario seguro, aquí nunca llega el número ni el CVV. */
    @Transactional
    public Vista crearMp(NuevoMp f, Long usuarioId) {
        if (!mercadoPago.habilitado()) {
            throw new NegocioException(HttpStatus.CONFLICT, "Mercado Pago no está activado en el servidor");
        }
        Map<String, String> errores = new LinkedHashMap<>();
        ValidacionException.agregar(errores, "alias", largo(f.alias(), 2, 60, "Escribe un alias de 2 a 60 caracteres"));
        ValidacionException.agregar(errores, "correo",
                f.correo() != null && f.correo().trim().length() <= 120 && CORREO.matcher(f.correo().trim()).matches()
                        ? null : "Escribe un correo válido");
        ValidacionException.agregar(errores, "token",
                f.token() != null && !f.token().isBlank() && f.token().length() <= 200 ? null : "Falta el código de la tarjeta");
        ValidacionException.lanzarSiHay(errores);

        if (metodos.countByActivoTrue() >= MAXIMO) {
            throw new NegocioException(HttpStatus.CONFLICT,
                    "Ya hay " + MAXIMO + " tarjetas activas. Desactiva una para agregar otra");
        }

        String correo = f.correo().trim();
        MercadoPagoService.TarjetaGuardada t = mercadoPago.guardarTarjeta(f.token().trim(), correo);
        if (!t.ultimos4().matches("\\d{4}") || t.metodo().isBlank()) {
            throw new NegocioException(HttpStatus.UNPROCESSABLE_ENTITY, "No se pudo leer la tarjeta guardada en Mercado Pago");
        }

        MetodoPago nuevo = new MetodoPago(f.alias().trim().replaceAll("\\s+", " "), t.tipo(), t.marca(),
                t.ultimos4(), t.tarjeta(), correo, usuarioId);
        nuevo.datosMercadoPago(t.cliente(), t.metodo(), t.emisor());
        nuevo.marcarPredeterminado(metodos.countByActivoTrue() == 0);
        try {
            return Vista.de(metodos.saveAndFlush(nuevo));
        } catch (DataIntegrityViolationException e) {
            throw new NegocioException(HttpStatus.CONFLICT, "Esa tarjeta ya está registrada");
        }
    }

    @Transactional
    public Vista crear(NuevoMetodo f, Long usuarioId) {
        Map<String, String> errores = new LinkedHashMap<>();
        ValidacionException.agregar(errores, "alias", largo(f.alias(), 2, 60, "Escribe un alias de 2 a 60 caracteres"));
        ValidacionException.agregar(errores, "nombres", largo(f.nombres(), 2, 60, "Escribe los nombres del titular"));
        ValidacionException.agregar(errores, "apellidos", largo(f.apellidos(), 2, 60, "Escribe los apellidos del titular"));
        ValidacionException.agregar(errores, "correo",
                f.correo() != null && f.correo().trim().length() <= 120 && CORREO.matcher(f.correo().trim()).matches()
                        ? null : "Escribe un correo válido");
        ValidacionException.agregar(errores, "telefono",
                f.telefono() != null && f.telefono().trim().matches("\\d{7,15}") ? null : "Solo números, de 7 a 15 dígitos");
        ValidacionException.agregar(errores, "direccion", largo(f.direccion(), 5, 100, "Escribe la dirección del titular"));
        ValidacionException.agregar(errores, "ultimos4",
                f.ultimos4() != null && f.ultimos4().matches("\\d{4}") ? null : "No se pudo leer la tarjeta");
        ValidacionException.agregar(errores, "tokenId",
                f.tokenId() != null && !f.tokenId().isBlank() && f.tokenId().length() <= 80 ? null : "Falta el código de la tarjeta");
        ValidacionException.lanzarSiHay(errores);

        if (metodos.countByActivoTrue() >= MAXIMO) {
            throw new NegocioException(HttpStatus.CONFLICT,
                    "Ya hay " + MAXIMO + " tarjetas activas. Desactiva una para agregar otra");
        }

        String correo = f.correo().trim();
        String referencia = pasarela.registrarTarjeta(new PasarelaPago.NuevaTarjeta(
                f.tokenId().trim(), f.nombres().trim(), f.apellidos().trim(), correo,
                f.telefono().trim(), f.direccion().trim()));

        MetodoPago nuevo = new MetodoPago(f.alias().trim().replaceAll("\\s+", " "), tipoDe(f.tipo()), marcaDe(f.marca()),
                f.ultimos4(), referencia, correo, usuarioId);
        nuevo.marcarPredeterminado(metodos.countByActivoTrue() == 0);
        return Vista.de(metodos.save(nuevo));
    }

    @Transactional
    public Vista predeterminar(Long id) {
        buscar(id);
        metodos.quitarPredeterminado();
        MetodoPago elegido = buscar(id);
        elegido.marcarPredeterminado(true);
        return Vista.de(metodos.save(elegido));
    }

    @Transactional
    public void desactivar(Long id) {
        MetodoPago metodo = buscar(id);
        boolean eraPredeterminada = metodo.isPredeterminado();
        metodo.desactivar();
        metodos.saveAndFlush(metodo);
        if (eraPredeterminada) {
            metodos.findByActivoTrueOrderByPredeterminadoDescIdAsc().stream().findFirst().ifPresent(otro -> {
                otro.marcarPredeterminado(true);
                metodos.save(otro);
            });
        }
    }

    private MetodoPago buscar(Long id) {
        return metodos.findByIdAndActivoTrue(id)
                .orElseThrow(() -> new NegocioException(HttpStatus.NOT_FOUND, "Tarjeta no encontrada"));
    }

    private static String largo(String valor, int minimo, int maximo, String mensaje) {
        int n = valor == null ? 0 : valor.trim().length();
        return n >= minimo && n <= maximo ? null : mensaje;
    }

    private static String tipoDe(String tipo) {
        String t = tipo == null ? "" : tipo.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("cred")) {
            return "Crédito";
        }
        if (t.startsWith("deb")) {
            return "Débito";
        }
        return "Tarjeta";
    }

    private static String marcaDe(String marca) {
        String m = marca == null ? "" : marca.trim();
        return MARCA.matcher(m).matches() ? m : "Tarjeta";
    }

    public record NuevoMetodo(String alias, String tokenId, String nombres, String apellidos, String correo,
                              String telefono, String direccion, String ultimos4, String marca, String tipo) { }

    public record NuevoMp(String alias, String token, String correo) { }

    public record Config(String proveedor, String clavePublica) { }

    public record Vista(Long id, String alias, String tipo, String marca, String ultimos4, boolean predeterminado,
                        OffsetDateTime creadoEn) {

        static Vista de(MetodoPago m) {
            return new Vista(m.getId(), m.getAlias(), m.getTipo(), m.getMarca(), m.getUltimos4(),
                    m.isPredeterminado(), m.getCreadoEn());
        }
    }
}
