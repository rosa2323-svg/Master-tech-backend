package utp.mastertech.mastertech.reporte;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Convierte un monto a letras al estilo de los comprobantes peruanos: "SON: DOS MIL CON 50/100 SOLES". */
public final class NumeroALetras {

    private static final String[] HASTA_29 = {"", "UNO", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO",
            "NUEVE", "DIEZ", "ONCE", "DOCE", "TRECE", "CATORCE", "QUINCE", "DIECISÉIS", "DIECISIETE", "DIECIOCHO",
            "DIECINUEVE", "VEINTE", "VEINTIUNO", "VEINTIDÓS", "VEINTITRÉS", "VEINTICUATRO", "VEINTICINCO",
            "VEINTISÉIS", "VEINTISIETE", "VEINTIOCHO", "VEINTINUEVE"};
    private static final String[] DECENAS = {"", "", "", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA", "SETENTA",
            "OCHENTA", "NOVENTA"};
    private static final String[] CENTENAS = {"", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS",
            "QUINIENTOS", "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS"};

    private NumeroALetras() {
    }

    public static String soles(BigDecimal monto) {
        BigDecimal m = (monto == null ? BigDecimal.ZERO : monto).setScale(2, RoundingMode.HALF_UP);
        if (m.signum() < 0 || m.compareTo(new BigDecimal("999999999.99")) > 0) {
            throw new IllegalArgumentException("Monto fuera de rango para convertir a letras: " + m);
        }
        long entero = m.longValue();
        int centimos = m.remainder(BigDecimal.ONE).movePointRight(2).intValue();
        return "SON: " + enLetras(entero) + " CON " + String.format("%02d", centimos) + "/100 SOLES";
    }

    static String enLetras(long n) {
        if (n == 0) return "CERO";
        long millones = n / 1_000_000;
        long miles = (n / 1000) % 1000;
        long resto = n % 1000;
        StringBuilder sb = new StringBuilder();
        if (millones > 0) {
            sb.append(millones == 1 ? "UN MILLÓN" : menorQueMil((int) millones, true) + " MILLONES");
        }
        if (miles > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(miles == 1 ? "MIL" : menorQueMil((int) miles, true) + " MIL");
        }
        if (resto > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(menorQueMil((int) resto, false));
        }
        return sb.toString();
    }

    /** apocopar: UNO→UN y VEINTIUNO→VEINTIÚN cuando va delante de "mil" o "millones". */
    private static String menorQueMil(int n, boolean apocopar) {
        if (n == 100) return "CIEN";
        if (n > 100) {
            int resto = n % 100;
            return CENTENAS[n / 100] + (resto > 0 ? " " + menorQueCien(resto, apocopar) : "");
        }
        return menorQueCien(n, apocopar);
    }

    private static String menorQueCien(int n, boolean apocopar) {
        if (n < 30) {
            if (apocopar && n == 1) return "UN";
            if (apocopar && n == 21) return "VEINTIÚN";
            return HASTA_29[n];
        }
        int u = n % 10;
        return DECENAS[n / 10] + (u > 0 ? " Y " + (apocopar && u == 1 ? "UN" : HASTA_29[u]) : "");
    }
}