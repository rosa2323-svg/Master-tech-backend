package utp.mastertech.mastertech.reporte;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

public final class GraficoBarras {

    public static final Color ROJO = new Color(0xDC3545);
    public static final Color VERDE = new Color(0x06D6A0);
    public static final Color AMARILLO = new Color(0xFFC107);
    public static final Color GRIS = new Color(0x6C757D);

    private static final Color TEXTO = new Color(0x6C757D);
    private static final Color REJILLA = new Color(0xDEE2E6);
    private static final Color FONDO_BARRA = new Color(0xDEE2E6);
    private static final int MAX_ETIQUETAS = 12;

    private GraficoBarras() {
    }

    /** Barra de progreso: fondo gris y relleno proporcional a fraccion (0 a 1). */
    public static BufferedImage barraProgreso(double fraccion, Color relleno, int ancho, int alto, int escala) {
        BufferedImage img = nuevaImagen(ancho, alto, escala);
        Graphics2D g = preparar(img, escala);
        g.setColor(FONDO_BARRA);
        g.fillRect(0, 0, ancho, alto);
        double f = Double.isNaN(fraccion) ? 0 : Math.max(0, Math.min(1, fraccion));
        if (f > 0) {
            g.setColor(relleno);
            g.fill(new java.awt.geom.Rectangle2D.Double(0, 0, ancho * f, alto));
        }
        g.dispose();
        return img;
    }

    /** Gráfico de barras verticales. enteros = true si el eje Y solo usa números enteros. */
    public static BufferedImage barras(List<String> etiquetas, List<? extends Number> valores, Color color,
                                       int ancho, int alto, int escala, boolean enteros) {
        BufferedImage img = nuevaImagen(ancho, alto, escala);
        Graphics2D g = preparar(img, escala);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 8));
        FontMetrics fm = g.getFontMetrics();

        int n = Math.min(etiquetas.size(), valores.size());
        double max = 0;
        for (int i = 0; i < n; i++) {
            max = Math.max(max, valores.get(i).doubleValue());
        }

        if (n == 0 || max <= 0) {
            g.setColor(TEXTO);
            String msg = "Sin datos en el periodo";
            g.drawString(msg, (ancho - fm.stringWidth(msg)) / 2f, alto / 2f);
            g.dispose();
            return img;
        }

        double paso = pasoEje(max, enteros);
        double tope = Math.ceil(max / paso) * paso;
        int marcas = (int) Math.round(tope / paso);

        DecimalFormat formato = new DecimalFormat(paso < 1 ? "#,##0.0" : "#,##0",
                DecimalFormatSymbols.getInstance(Locale.US));
        int anchoEjeY = 0;
        for (int k = 0; k <= marcas; k++) {
            anchoEjeY = Math.max(anchoEjeY, fm.stringWidth(formato.format(k * paso)));
        }
        int izquierda = anchoEjeY + 8;
        int derecha = 4;
        int arriba = 8;
        int abajo = fm.getHeight() + 6;
        double areaAncho = ancho - izquierda - derecha;
        double areaAlto = alto - arriba - abajo;

        g.setStroke(new BasicStroke(0.5f));
        for (int k = 0; k <= marcas; k++) {
            double y = arriba + areaAlto - (k * paso / tope) * areaAlto;
            g.setColor(REJILLA);
            g.draw(new java.awt.geom.Line2D.Double(izquierda, y, ancho - derecha, y));
            g.setColor(TEXTO);
            String t = formato.format(k * paso);
            g.drawString(t, izquierda - 4 - fm.stringWidth(t), (float) (y + fm.getAscent() / 2.0 - 1));
        }

        double ranura = areaAncho / n;
        double grosor = Math.min(ranura * 0.7, 28);
        int cadaCuanto = (int) Math.ceil(n / (double) MAX_ETIQUETAS);
        for (int i = 0; i < n; i++) {
            double v = valores.get(i).doubleValue();
            double h = v / tope * areaAlto;
            double x = izquierda + ranura * i + (ranura - grosor) / 2;
            if (h > 0) {
                g.setColor(color);
                double radio = Math.min(3, grosor / 2);
                g.fill(new RoundRectangle2D.Double(x, arriba + areaAlto - h, grosor, h, radio * 2, radio * 2));
                if (h > radio) {
                    g.fill(new java.awt.geom.Rectangle2D.Double(x, arriba + areaAlto - radio, grosor, radio));
                }
            }
            if (i % cadaCuanto == 0) {
                g.setColor(TEXTO);
                String t = etiquetas.get(i);
                float tx = (float) (x + grosor / 2 - fm.stringWidth(t) / 2.0);
                tx = Math.max(izquierda, Math.min(tx, ancho - derecha - fm.stringWidth(t)));
                g.drawString(t, tx, (float) (arriba + areaAlto + fm.getAscent() + 3));
            }
        }
        g.dispose();
        return img;
    }

    static double pasoEje(double max, boolean enteros) {
        double bruto = max / 4;
        double magnitud = Math.pow(10, Math.floor(Math.log10(bruto)));
        double norm = bruto / magnitud;
        double paso = (norm <= 1 ? 1 : norm <= 2 ? 2 : norm <= 5 ? 5 : 10) * magnitud;
        return enteros ? Math.max(1, paso) : paso;
    }

    private static BufferedImage nuevaImagen(int ancho, int alto, int escala) {
        return new BufferedImage(ancho * escala, alto * escala, BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D preparar(BufferedImage img, int escala) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.scale(escala, escala);
        return g;
    }
}