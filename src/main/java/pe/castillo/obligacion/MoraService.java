package pe.castillo.obligacion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Mora de una deuda vencida: interés simple sobre el monto, con la tasa anual configurada
 * (por defecto el interés legal del BCRP, aprox. 2% anual). El Código Civil no permite capitalizar intereses.
 */
@Component
public class MoraService {

    private final BigDecimal tasaAnual;

    public MoraService(@Value("${castillo.mora.tasa-anual:2.0}") BigDecimal tasaAnual) {
        this.tasaAnual = tasaAnual;
    }

    public BigDecimal tasaAnual() {
        return tasaAnual;
    }

    /** La mora corre mientras la deuda siga sin pagarse y ya pasó su fecha: Vencida u Observada (voucher rechazado). */
    public boolean corre(EstadoMostrado estado) {
        return estado == EstadoMostrado.VENCIDO || estado == EstadoMostrado.OBSERVADO;
    }

    public long diasAtraso(LocalDate vencimiento, LocalDate hasta) {
        return Math.max(0, ChronoUnit.DAYS.between(vencimiento, hasta));
    }

    /** monto × tasa anual × días de atraso ÷ 365 (la tasa viene en porcentaje: 2 = 2%). */
    public BigDecimal mora(BigDecimal monto, LocalDate vencimiento, LocalDate hasta) {
        return monto.multiply(tasaAnual).multiply(BigDecimal.valueOf(diasAtraso(vencimiento, hasta)))
                .divide(BigDecimal.valueOf(36500), 2, RoundingMode.HALF_UP);
    }
}
