package pe.castillo.reporte;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import pe.castillo.obligacion.ObligacionResumen;

final class ReportePdf implements AutoCloseable {

    private static final String[] MESES = {"Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto",
            "Setiembre", "Octubre", "Noviembre", "Diciembre"};
    private static final String[] TITULOS = {"Vence", "Concepto", "Categoría", "A quién se paga", "Monto", "Mora", "Total", "Estado"};
    private static final float[] ANCHOS = {48f, 86f, 56f, 94f, 56f, 46f, 59f, 70f};
    private static final float MARGEN = 40f;
    private static final float ANCHO_UTIL = 515f;
    private static final float ANCHO_ANTES_DE_ESTADO = 445f;
    private static final float ALTO_FILA = 18f;
    private static final float ALTO_TARJETA = 58f;
    private static final float TAMANO = 8.5f;
    private static final float TAMANO_INSIGNIA = 7.5f;
    private static final int[] NEGRO = {0, 0, 0};
    private static final int[] GRIS = {95, 95, 95};
    private static final int[] CLARO = {195, 195, 190};
    private static final int[] BLANCO = {255, 255, 255};
    private static final int[] CARBON = {23, 25, 24};
    private static final int[] TURQUESA = {85, 197, 190};
    private static final int[] AMARILLO = {241, 203, 98};
    private static final int[] CORAL = {234, 137, 123};
    private static final int[] LILA = {200, 182, 242};
    private static final int[] NARANJA = {246, 185, 139};
    private static final int[] HUESO = {244, 243, 238};
    private static final int[] LINEA = {215, 215, 210};
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private record Categoria(String nombre, int cantidad, BigDecimal total) { }

    private final PDDocument documento = new PDDocument();
    private final PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font negrita = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private PDPageContentStream hoja;
    private String empresa;
    private YearMonth mes;
    private LocalDateTime generado;
    private boolean enTabla;
    private float y;

    private ReportePdf() { }

    static String nombreMes(YearMonth mes) {
        return MESES[mes.getMonthValue() - 1] + " de " + mes.getYear();
    }

    static String soles(BigDecimal valor) {
        return String.format(Locale.US, "S/ %,.2f", valor);
    }

    static byte[] generar(String empresa, YearMonth mes, List<ObligacionResumen> filas, BigDecimal totalAnterior,
                          LocalDateTime generado) {
        try (ReportePdf pdf = new ReportePdf()) {
            return pdf.armar(empresa, mes, filas, totalAnterior, generado);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private byte[] armar(String empresa, YearMonth mes, List<ObligacionResumen> filas, BigDecimal totalAnterior,
                         LocalDateTime generado) throws IOException {
        this.empresa = empresa;
        this.mes = mes;
        this.generado = generado;
        BigDecimal pagado = BigDecimal.ZERO;
        BigDecimal pendiente = BigDecimal.ZERO;
        BigDecimal vencido = BigDecimal.ZERO;
        int nPagado = 0;
        int nPendiente = 0;
        int nVencido = 0;
        for (ObligacionResumen o : filas) {
            if ("PAGADO".equals(o.estado())) {
                pagado = pagado.add(o.monto());
                nPagado++;
            } else if ("VENCIDO".equals(o.estado())) {
                vencido = vencido.add(o.monto());
                nVencido++;
            } else {
                pendiente = pendiente.add(o.monto());
                nPendiente++;
            }
        }
        BigDecimal total = pagado.add(pendiente).add(vencido);
        BigDecimal mora = BigDecimal.ZERO;
        for (ObligacionResumen o : filas) {
            mora = mora.add(o.mora());
        }

        nuevaPagina();
        encabezado();
        float ancho = (ANCHO_UTIL - 30f) / 4f;
        tarjeta(MARGEN, ancho, "Total del mes", total, cuenta(filas.size()), CARBON);
        tarjeta(MARGEN + (ancho + 10f), ancho, "Pagado", pagado,
                cuenta(nPagado) + " - " + porcentaje(pagado, total) + "%", TURQUESA);
        tarjeta(MARGEN + 2 * (ancho + 10f), ancho, "Pendiente", pendiente,
                cuenta(nPendiente) + " - " + porcentaje(pendiente, total) + "%", AMARILLO);
        tarjeta(MARGEN + 3 * (ancho + 10f), ancho, "Vencido", vencido,
                cuenta(nVencido) + " - " + porcentaje(vencido, total) + "%", CORAL);
        y -= ALTO_TARJETA + 18f;

        if (mora.signum() > 0) {
            caja(MARGEN, y - 20f, ANCHO_UTIL, 24f, HUESO);
            borde(MARGEN, y - 20f, ANCHO_UTIL, 24f, CARBON);
            texto(negrita, 9f, MARGEN + 8f, y - 12f, NEGRO, "Mora estimada hasta hoy: " + soles(mora)
                    + "   |   Total con mora: " + soles(total.add(mora)));
            y -= 38f;
        }

        if (filas.isEmpty()) {
            texto(normal, 10f, MARGEN, y, GRIS, "No hay deudas con vencimiento en este mes.");
        } else {
            barra(pagado, pendiente, vencido, total);
            String comparacion = comparar(total, totalAnterior);
            if (!comparacion.isEmpty()) {
                texto(normal, 9f, MARGEN, y, GRIS, comparacion);
                y -= 24f;
            }
            titulo("Resumen por categoría");
            categorias(filas);
            titulo("Detalle de deudas");
            enTabla = true;
            encabezadoTabla();
            for (ObligacionResumen o : filas) {
                asegurar(ALTO_FILA);
                fila(o);
            }
            asegurar(ALTO_FILA);
            filaTotal(total, mora, filas.size());
            enTabla = false;
        }

        cerrarHoja();
        pie();
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        documento.save(salida);
        return salida.toByteArray();
    }

    private void encabezado() throws IOException {
        float alto = PDRectangle.A4.getHeight();
        caja(0f, alto - 84f, PDRectangle.A4.getWidth(), 84f, CARBON);
        caja(MARGEN, alto - 60f, 32f, 32f, TURQUESA);
        texto(negrita, 20f, MARGEN + (32f - ancho(negrita, 20f, "C")) / 2f, alto - 52f, CARBON, "C");
        texto(negrita, 17f, MARGEN + 44f, alto - 42f, BLANCO, "Reporte mensual de deudas");
        texto(normal, 10f, MARGEN + 44f, alto - 58f, CLARO, empresa + " - " + nombreMes(mes));
        textoDerecha(normal, 8.5f, MARGEN + ANCHO_UTIL, alto - 42f, CLARO, "Generado el " + generado.format(FECHA_HORA));
        y = alto - 84f - 26f;
    }

    private void tarjeta(float x, float ancho, String titulo, BigDecimal monto, String detalle, int[] color)
            throws IOException {
        caja(x, y - ALTO_TARJETA, ancho, ALTO_TARJETA, BLANCO);
        caja(x, y - 4f, ancho, 4f, color);
        borde(x, y - ALTO_TARJETA, ancho, ALTO_TARJETA, CARBON);
        texto(negrita, 7f, x + 8f, y - 18f, GRIS, titulo.toUpperCase(Locale.ROOT));
        texto(negrita, 13f, x + 8f, y - 35f, NEGRO, soles(monto));
        texto(normal, 7.5f, x + 8f, y - 49f, GRIS, detalle);
    }

    private void barra(BigDecimal pagado, BigDecimal pendiente, BigDecimal vencido, BigDecimal total)
            throws IOException {
        BigDecimal[] partes = {pagado, pendiente, vencido};
        int[][] colores = {TURQUESA, AMARILLO, CORAL};
        String[] nombres = {"Pagado", "Pendiente", "Vencido"};
        float x = MARGEN;
        for (int i = 0; i < partes.length; i++) {
            float ancho = total.signum() == 0 ? 0f : ANCHO_UTIL * partes[i].floatValue() / total.floatValue();
            if (ancho > 0f) {
                caja(x, y - 10f, ancho, 10f, colores[i]);
                x += ancho;
            }
        }
        borde(MARGEN, y - 10f, ANCHO_UTIL, 10f, CARBON);
        y -= 25f;
        float leyenda = MARGEN;
        for (int i = 0; i < partes.length; i++) {
            String texto = nombres[i] + " " + porcentaje(partes[i], total) + "%";
            caja(leyenda, y - 1f, 7f, 7f, colores[i]);
            borde(leyenda, y - 1f, 7f, 7f, CARBON);
            texto(normal, 8f, leyenda + 11f, y, GRIS, texto);
            leyenda += 11f + ancho(normal, 8f, texto) + 18f;
        }
        y -= 20f;
    }

    private String comparar(BigDecimal total, BigDecimal anterior) {
        if (anterior == null) {
            return "";
        }
        YearMonth previo = mes.minusMonths(1);
        String nombre = MESES[previo.getMonthValue() - 1].toLowerCase(Locale.ROOT) + " de " + previo.getYear();
        if (anterior.signum() == 0) {
            return total.signum() == 0 ? "" : "Sin deudas en " + nombre + " para comparar";
        }
        BigDecimal diferencia = total.subtract(anterior);
        if (diferencia.signum() == 0) {
            return "Igual que " + nombre;
        }
        String signo = diferencia.signum() > 0 ? "+" : "-";
        return "Frente a " + nombre + ": " + signo + soles(diferencia.abs()) + " (" + signo
                + porcentaje(diferencia.abs(), anterior) + "%)";
    }

    private void titulo(String contenido) throws IOException {
        asegurar(70f);
        texto(negrita, 11f, MARGEN, y, NEGRO, contenido);
        y -= 18f;
    }

    private void categorias(List<ObligacionResumen> filas) throws IOException {
        Map<String, List<ObligacionResumen>> grupos = new LinkedHashMap<>();
        for (ObligacionResumen o : filas) {
            grupos.computeIfAbsent(o.categoria(), k -> new ArrayList<>()).add(o);
        }
        List<Categoria> categorias = new ArrayList<>();
        for (Map.Entry<String, List<ObligacionResumen>> grupo : grupos.entrySet()) {
            BigDecimal suma = BigDecimal.ZERO;
            for (ObligacionResumen o : grupo.getValue()) {
                suma = suma.add(o.monto());
            }
            categorias.add(new Categoria(grupo.getKey(), grupo.getValue().size(), suma));
        }
        categorias.sort(Comparator.comparing(Categoria::total).reversed());
        BigDecimal mayor = categorias.get(0).total();

        caja(MARGEN, y - ALTO_FILA, ANCHO_UTIL, ALTO_FILA, HUESO);
        texto(negrita, 8f, MARGEN + 4f, y - 12f, GRIS, "Categoría");
        textoDerecha(negrita, 8f, MARGEN + 250f, y - 12f, GRIS, "Deudas");
        textoDerecha(negrita, 8f, MARGEN + 350f, y - 12f, GRIS, "Monto");
        texto(negrita, 8f, MARGEN + 370f, y - 12f, GRIS, "Proporción");
        y -= ALTO_FILA;
        for (Categoria c : categorias) {
            asegurar(ALTO_FILA);
            float largo = mayor.signum() == 0 ? 2f : Math.max(2f, 140f * c.total().floatValue() / mayor.floatValue());
            texto(normal, TAMANO, MARGEN + 4f, y - 12f, NEGRO, ajustar(normal, TAMANO, c.nombre(), 230f));
            textoDerecha(normal, TAMANO, MARGEN + 250f, y - 12f, NEGRO, String.valueOf(c.cantidad()));
            textoDerecha(normal, TAMANO, MARGEN + 350f, y - 12f, NEGRO, soles(c.total()));
            caja(MARGEN + 370f, y - 13f, largo, 8f, TURQUESA);
            linea(MARGEN, y - ALTO_FILA, MARGEN + ANCHO_UTIL, y - ALTO_FILA);
            y -= ALTO_FILA;
        }
        y -= 16f;
    }

    private void encabezadoTabla() throws IOException {
        caja(MARGEN, y - ALTO_FILA, ANCHO_UTIL, ALTO_FILA, CARBON);
        celdas(TITULOS, negrita, BLANCO);
        y -= ALTO_FILA;
    }

    private void fila(ObligacionResumen o) throws IOException {
        celdas(new String[] {o.fechaVencimiento().format(FECHA), o.concepto(), o.categoria(), o.beneficiario(),
                soles(o.monto()), o.mora().signum() > 0 ? soles(o.mora()) : "-", soles(o.total())}, normal, NEGRO);
        insignia(MARGEN + ANCHO_ANTES_DE_ESTADO + 4f, ANCHOS[7] - 8f, o);
        linea(MARGEN, y - ALTO_FILA, MARGEN + ANCHO_UTIL, y - ALTO_FILA);
        y -= ALTO_FILA;
    }

    private void filaTotal(BigDecimal total, BigDecimal mora, int cantidad) throws IOException {
        caja(MARGEN, y - ALTO_FILA, ANCHO_UTIL, ALTO_FILA, HUESO);
        borde(MARGEN, y - ALTO_FILA, ANCHO_UTIL, ALTO_FILA, CARBON);
        texto(negrita, TAMANO, MARGEN + 4f, y - 12f, NEGRO, "Total del mes (" + cuenta(cantidad) + ")");
        float monto = MARGEN + ANCHOS[0] + ANCHOS[1] + ANCHOS[2] + ANCHOS[3] + ANCHOS[4];
        textoDerecha(negrita, TAMANO, monto - 4f, y - 12f, NEGRO, soles(total));
        textoDerecha(negrita, TAMANO, monto + ANCHOS[5] - 4f, y - 12f, NEGRO, mora.signum() > 0 ? soles(mora) : "-");
        textoDerecha(negrita, TAMANO, monto + ANCHOS[5] + ANCHOS[6] - 4f, y - 12f, NEGRO, soles(total.add(mora)));
        y -= ALTO_FILA;
    }

    private void celdas(String[] valores, PDType1Font fuente, int[] color) throws IOException {
        float x = MARGEN;
        for (int i = 0; i < valores.length; i++) {
            String contenido = ajustar(fuente, TAMANO, valores[i], ANCHOS[i] - 8f);
            if (i >= 4 && i <= 6) {
                textoDerecha(fuente, TAMANO, x + ANCHOS[i] - 4f, y - 12f, color, contenido);
            } else {
                texto(fuente, TAMANO, x + 4f, y - 12f, color, contenido);
            }
            x += ANCHOS[i];
        }
    }

    private void insignia(float x, float maximo, ObligacionResumen o) throws IOException {
        String etiqueta = o.estadoEtiqueta();
        if ("VENCIDO".equals(o.estado()) && o.diasParaVencer() < 0) {
            etiqueta += " " + (-o.diasParaVencer()) + " d";
        }
        String contenido = ajustar(negrita, TAMANO_INSIGNIA, etiqueta, maximo - 8f);
        float ancho = ancho(negrita, TAMANO_INSIGNIA, contenido) + 8f;
        caja(x, y - 15f, ancho, 11f, colorEstado(o.estado()));
        borde(x, y - 15f, ancho, 11f, CARBON);
        texto(negrita, TAMANO_INSIGNIA, x + 4f, y - 11.5f, NEGRO, contenido);
    }

    private static int[] colorEstado(String estado) {
        return switch (estado) {
            case "PAGADO" -> TURQUESA;
            case "VENCIDO" -> CORAL;
            case "POR_VENCER" -> AMARILLO;
            case "EN_ESPERA", "EN_VERIFICACION" -> LILA;
            case "OBSERVADO" -> NARANJA;
            default -> HUESO;
        };
    }

    private void asegurar(float alto) throws IOException {
        if (y - alto < 55f) {
            nuevaPagina();
            if (enTabla) {
                encabezadoTabla();
            }
        }
    }

    private void nuevaPagina() throws IOException {
        cerrarHoja();
        PDPage pagina = new PDPage(PDRectangle.A4);
        documento.addPage(pagina);
        hoja = new PDPageContentStream(documento, pagina);
        y = PDRectangle.A4.getHeight() - 50f;
    }

    private void pie() throws IOException {
        int paginas = documento.getNumberOfPages();
        for (int i = 0; i < paginas; i++) {
            hoja = new PDPageContentStream(documento, documento.getPage(i), PDPageContentStream.AppendMode.APPEND,
                    true, true);
            linea(MARGEN, 40f, MARGEN + ANCHO_UTIL, 40f);
            texto(normal, 8f, MARGEN, 27f, GRIS, empresa + " - Reporte de " + nombreMes(mes));
            textoDerecha(normal, 8f, MARGEN + ANCHO_UTIL, 27f, GRIS, "Página " + (i + 1) + " de " + paginas);
            cerrarHoja();
        }
    }

    private void relleno(int[] color) throws IOException {
        hoja.setNonStrokingColor(color[0] / 255f, color[1] / 255f, color[2] / 255f);
    }

    private void trazo(int[] color) throws IOException {
        hoja.setStrokingColor(color[0] / 255f, color[1] / 255f, color[2] / 255f);
    }

    private void caja(float x, float posicionY, float ancho, float alto, int[] color) throws IOException {
        relleno(color);
        hoja.addRect(x, posicionY, ancho, alto);
        hoja.fill();
    }

    private void borde(float x, float posicionY, float ancho, float alto, int[] color) throws IOException {
        trazo(color);
        hoja.setLineWidth(0.7f);
        hoja.addRect(x, posicionY, ancho, alto);
        hoja.stroke();
    }

    private void linea(float desde, float posicionY, float hasta) throws IOException {
        linea(desde, posicionY, hasta, posicionY);
    }

    private void linea(float x1, float y1, float x2, float y2) throws IOException {
        trazo(LINEA);
        hoja.setLineWidth(0.7f);
        hoja.moveTo(x1, y1);
        hoja.lineTo(x2, y2);
        hoja.stroke();
    }

    private void texto(PDType1Font fuente, float tamano, float x, float posicionY, int[] color, String contenido)
            throws IOException {
        relleno(color);
        hoja.beginText();
        hoja.setFont(fuente, tamano);
        hoja.newLineAtOffset(x, posicionY);
        hoja.showText(limpio(fuente, contenido));
        hoja.endText();
    }

    private void textoDerecha(PDType1Font fuente, float tamano, float derecha, float posicionY, int[] color,
                              String contenido) throws IOException {
        String limpio = limpio(fuente, contenido);
        texto(fuente, tamano, derecha - ancho(fuente, tamano, limpio), posicionY, color, limpio);
    }

    private String ajustar(PDType1Font fuente, float tamano, String contenido, float maximo) throws IOException {
        String texto = limpio(fuente, contenido);
        if (ancho(fuente, tamano, texto) <= maximo) {
            return texto;
        }
        while (!texto.isEmpty() && ancho(fuente, tamano, texto + "...") > maximo) {
            texto = texto.substring(0, texto.length() - 1);
        }
        return texto + "...";
    }

    private float ancho(PDType1Font fuente, float tamano, String contenido) throws IOException {
        return fuente.getStringWidth(contenido) / 1000f * tamano;
    }

    private String limpio(PDType1Font fuente, String contenido) {
        StringBuilder resultado = new StringBuilder();
        contenido.codePoints().forEach(codigo -> {
            if (Character.isWhitespace(codigo)) {
                resultado.append(' ');
                return;
            }
            String caracter = new String(Character.toChars(codigo));
            try {
                fuente.encode(caracter);
                resultado.append(caracter);
            } catch (IOException | IllegalArgumentException e) {
                resultado.append('?');
            }
        });
        return resultado.toString();
    }

    private static String cuenta(int cantidad) {
        return cantidad + (cantidad == 1 ? " deuda" : " deudas");
    }

    private static int porcentaje(BigDecimal parte, BigDecimal total) {
        if (total.signum() == 0) {
            return 0;
        }
        return parte.multiply(BigDecimal.valueOf(100)).divide(total, 0, RoundingMode.HALF_UP).intValue();
    }

    private void cerrarHoja() throws IOException {
        if (hoja != null) {
            hoja.close();
            hoja = null;
        }
    }

    @Override
    public void close() throws IOException {
        cerrarHoja();
        documento.close();
    }
}
