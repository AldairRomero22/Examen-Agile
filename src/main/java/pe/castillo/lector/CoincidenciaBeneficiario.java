package pe.castillo.lector;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reconoce, en el texto de un documento, a cuál de los beneficiarios registrados corresponde.
 *
 * 1) Por documento (RUC o DNI): es lo más seguro, porque aparece tal cual en facturas y recibos.
 *    Si el documento de un beneficiario aparece como número aparte, es ese. Si hay varios, el que aparece primero
 *    (el emisor suele ir arriba; el RUC del cliente casi nunca está registrado como beneficiario).
 * 2) Si no, por nombre: solo si el nombre completo (sin tildes ni signos, mínimo 6 letras) aparece en el texto
 *    y es un único beneficiario.
 *
 * Si no hay una coincidencia clara, devuelve null: es preferible que el asistente lo elija a que se equivoque.
 * Es una clase sin dependencias de Spring, para poder probarla sola.
 */
public final class CoincidenciaBeneficiario {

    /** Los datos mínimos de un beneficiario para compararlo. */
    public record Candidato(Long id, String nombre, String documento) { }

    private CoincidenciaBeneficiario() { }

    public static Long buscar(String texto, List<Candidato> candidatos) {
        if (texto == null || texto.isBlank() || candidatos == null || candidatos.isEmpty()) {
            return null;
        }
        // 1) por documento
        Long porDocumento = null;
        int posicionMasTemprana = Integer.MAX_VALUE;
        for (Candidato c : candidatos) {
            if (c.documento() == null || c.documento().isBlank()) {
                continue;
            }
            Matcher m = Pattern.compile("(?<!\\d)" + Pattern.quote(c.documento().trim()) + "(?!\\d)").matcher(texto);
            if (m.find() && m.start() < posicionMasTemprana) {
                posicionMasTemprana = m.start();
                porDocumento = c.id();
            }
        }
        if (porDocumento != null) {
            return porDocumento;
        }
        // 2) por nombre, solo si es único
        String textoSimple = " " + ExtractorDatosDocumento.simplificar(texto) + " ";
        Long porNombre = null;
        int coincidencias = 0;
        for (Candidato c : candidatos) {
            String nombre = ExtractorDatosDocumento.simplificar(c.nombre());
            if (nombre.length() >= 6 && textoSimple.contains(" " + nombre + " ")) {
                porNombre = c.id();
                coincidencias++;
            }
        }
        return coincidencias == 1 ? porNombre : null;
    }

    private static final java.util.Set<String> SIN_VALOR = java.util.Set.of(
            "SAC", "SA", "SRL", "EIRL", "SAA", "LTDA", "DE", "DEL", "LA", "EL", "LOS", "LAS", "Y", "E", "SOCIEDAD",
            "ANONIMA", "CERRADA", "EMPRESA", "INDIVIDUAL", "RESPONSABILIDAD", "LIMITADA");

    /**
     * ¿El destinatario leído del voucher (o su texto completo) corresponde al beneficiario de la deuda?
     * Sí si aparece su RUC/DNI, o si aparecen las palabras de su nombre (al menos el 60 %, sin contar SAC, S.A., etc.).
     */
    public static boolean destinoCoincide(String leido, String beneficiarioNombre, String beneficiarioDocumento) {
        if (leido == null || leido.isBlank()) {
            return false;
        }
        if (beneficiarioDocumento != null && !beneficiarioDocumento.isBlank()
                && Pattern.compile("(?<!\\d)" + Pattern.quote(beneficiarioDocumento.trim()) + "(?!\\d)").matcher(leido).find()) {
            return true;
        }
        String texto = " " + ExtractorDatosDocumento.simplificar(leido) + " ";
        List<String> palabras = java.util.Arrays.stream(ExtractorDatosDocumento.simplificar(beneficiarioNombre).split(" "))
                .filter(p -> p.length() >= 3 && !SIN_VALOR.contains(p)).toList();
        if (palabras.isEmpty()) {
            return false;
        }
        long presentes = palabras.stream().filter(p -> texto.contains(" " + p + " ")).count();
        return presentes >= Math.ceil(palabras.size() * 0.6);
    }
}
