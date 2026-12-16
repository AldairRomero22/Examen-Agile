package pe.castillo.obligacion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Una obligación tal como la ven las pantallas (lista del mes y alertas). beneficiario = a quién se paga.
 * diasParaVencer: días que faltan para el vencimiento (0 = vence hoy, negativo = días de atraso).
 * diasAtraso, mora y total: solo en deudas Vencidas (mora = interés simple hasta hoy; total = monto + mora).
 * Se calculan al consultar, así que cambian cada día.
 */
public record ObligacionResumen(
        Long id,
        String concepto,
        String categoria,
        String beneficiario,
        String ruc,
        LocalDate fechaVencimiento,
        BigDecimal monto,
        String estado,
        String estadoEtiqueta,
        long diasParaVencer,
        long diasAtraso,
        BigDecimal mora,
        BigDecimal total) {

    /** Sin mora (para avisos y reportes). */
    public static ObligacionResumen de(Obligacion o, LocalDate hoy) {
        return de(o, hoy, null);
    }

    public static ObligacionResumen de(Obligacion o, LocalDate hoy, MoraService moras) {
        EstadoMostrado estado = EstadoMostrado.de(o, hoy);
        boolean conMora = moras != null && estado == EstadoMostrado.VENCIDO;
        long atraso = conMora ? moras.diasAtraso(o.getFechaVencimiento(), hoy) : 0;
        BigDecimal mora = conMora ? moras.mora(o.getMonto(), o.getFechaVencimiento(), hoy) : BigDecimal.ZERO;
        return new ObligacionResumen(
                o.getId(),
                o.getConcepto(),
                o.getCategoria().getNombre(),
                o.getBeneficiarioNombre(),
                o.getBeneficiarioDocumento(),
                o.getFechaVencimiento(),
                o.getMonto(),
                estado.name(),
                estado.getEtiqueta(),
                ChronoUnit.DAYS.between(hoy, o.getFechaVencimiento()),
                atraso,
                mora,
                o.getMonto().add(mora));
    }
}
