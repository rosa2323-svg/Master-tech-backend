package utp.mastertech.mastertech.reporte;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import utp.mastertech.mastertech.dto.ConcentracionIngresosDTO;
import utp.mastertech.mastertech.dto.IngresoDiarioDTO;
import utp.mastertech.mastertech.dto.IngresoPromedioDTO;
import utp.mastertech.mastertech.dto.ProductosVendidosDTO;
import utp.mastertech.mastertech.dto.TendenciaPuntoDTO;
import utp.mastertech.mastertech.repository.ConteoDiaProjection;
import utp.mastertech.mastertech.repository.UsuarioRepository;
import utp.mastertech.mastertech.repository.VentaRepository;
import utp.mastertech.mastertech.service.DashboardService;
import utp.mastertech.mastertech.service.PdfStorageService;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DashboardReporteService {

    static final String PLANTILLA = "/reportes/dashboard_kpi_mastertech.jrxml";
    static final String PARAMETRO = "DATOS";

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter GENERADO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DIA_MES = DateTimeFormatter.ofPattern("dd/MM");
    private static final String[] DIAS_SEMANA = {"Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom"};
    private static final int ESCALA_GRAFICO = 3;
    private static final int ESCALA_BARRA = 5;

    @Autowired
    private DashboardService dashboardService;
    @Autowired
    private VentaRepository ventaRepository;
    @Autowired
    private UsuarioRepository usuarioRepository;
    @Autowired
    private PdfStorageService pdfStorage;

    private volatile JasperReport plantillaCompilada;

    public byte[] generarPdf(LocalDate desde, LocalDate hasta, String agrupar, String metrica) {
        Map<String, Object> parametros = new HashMap<>();
        parametros.put(PARAMETRO, construirDatos(desde, hasta, agrupar, metrica));
        parametros.put(JRParameter.REPORT_LOCALE, new Locale("es", "PE"));
        try {
            JasperPrint impreso = JasperFillManager.fillReport(plantilla(), parametros, new JREmptyDataSource(1));
            byte[] pdf = JasperExportManager.exportReportToPdf(impreso);
            pdfStorage.guardarDashboard(desde, hasta, pdf);
            return pdf;
        } catch (JRException e) {
            throw new IllegalStateException("No se pudo generar el PDF del dashboard: " + e.getMessage(), e);
        }
    }

    private JasperReport plantilla() {
        JasperReport p = plantillaCompilada;
        if (p == null) {
            synchronized (this) {
                p = plantillaCompilada;
                if (p == null) {
                    try (InputStream in = DashboardReporteService.class.getResourceAsStream(PLANTILLA)) {
                        if (in == null) {
                            throw new IllegalStateException("No se encontró la plantilla " + PLANTILLA);
                        }
                        p = JasperCompileManager.compileReport(in);
                        plantillaCompilada = p;
                    } catch (IOException | JRException e) {
                        throw new IllegalStateException("No se pudo compilar la plantilla " + PLANTILLA
                                + ": " + e.getMessage(), e);
                    }
                }
            }
        }
        return p;
    }

    public Map<String, Object> construirDatos(LocalDate desde, LocalDate hasta, String agrupar, String metrica) {
        LocalDate fin = hasta != null ? hasta : LocalDate.now();
        LocalDate ini = desde != null ? desde : fin.minusDays(29);
        if (ini.isAfter(fin)) {
            throw new IllegalArgumentException("'desde' no puede ser posterior a 'hasta'");
        }
        String modo = agrupar == null ? "dia" : agrupar.toLowerCase(Locale.ROOT);
        String met = metrica == null ? "unidades" : metrica.toLowerCase(Locale.ROOT);
        if (!List.of("unidades", "ordenes", "ingreso").contains(met)) {
            throw new IllegalArgumentException("El parámetro 'metrica' debe ser unidades, ordenes o ingreso");
        }

        LocalDateTime d = ini.atStartOfDay();
        LocalDateTime h = fin.plusDays(1).atStartOfDay();
        long dias = ChronoUnit.DAYS.between(ini, fin) + 1;

        List<TendenciaPuntoDTO> tendencia = dashboardService.tendenciaVentas(ini, fin, modo);
        ProductosVendidosDTO vendidos = dashboardService.productosVendidos(ini, fin);
        IngresoDiarioDTO diario = dashboardService.ingresoDiario();
        IngresoPromedioDTO promedio = dashboardService.ingresoPromedio(ini, fin);
        ConcentracionIngresosDTO conc = dashboardService.concentracionIngresos(ini, fin);
        List<ConteoDiaProjection> clientes = ventaRepository.clientesPorDia(d, h);
        List<ConteoDiaProjection> registros = usuarioRepository.registrosPorDia(d, h);

        Map<String, Object> m = new LinkedHashMap<>();

        // ---- Encabezado ----
        m.put("periodo.etiqueta", "Últimos " + dias + " días");
        m.put("periodo.rango", "Del " + ini + " al " + fin);
        m.put("generado", "Generado el " + LocalDateTime.now(LIMA).format(GENERADO));

        // ---- KPI ----
        List<ProductosVendidosDTO.Item> top = vendidos.getTopProductos();
        m.put("kpi.topNombre", top.isEmpty() ? "Sin ventas en el periodo" : top.get(0).getNombre());
        m.put("kpi.topUnidades", top.isEmpty() ? "" : top.get(0).getUnidades() + " unidades");

        long[] clientesDia = new long[(int) dias];
        long[] registrosDia = new long[(int) dias];
        for (ConteoDiaProjection c : clientes) {
            int i = (int) ChronoUnit.DAYS.between(ini, c.getDia());
            if (i >= 0 && i < dias) clientesDia[i] = c.getTotal();
        }
        for (ConteoDiaProjection c : registros) {
            int i = (int) ChronoUnit.DAYS.between(ini, c.getDia());
            if (i >= 0 && i < dias) registrosDia[i] = c.getTotal();
        }
        long sumaClientes = 0;
        long totalNuevos = 0;
        long[] porDiaSemana = new long[7];
        List<String> etiquetasDias = new ArrayList<>();
        List<Long> clientesLista = new ArrayList<>();
        List<Long> registrosLista = new ArrayList<>();
        for (int i = 0; i < dias; i++) {
            LocalDate dia = ini.plusDays(i);
            sumaClientes += clientesDia[i];
            totalNuevos += registrosDia[i];
            porDiaSemana[dia.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue()] += clientesDia[i];
            etiquetasDias.add(dia.format(DIA_MES));
            registrosLista.add(registrosDia[i]);
        }
        for (long v : porDiaSemana) clientesLista.add(v);
        m.put("kpi.clientesProm", String.format(Locale.US, "%.1f", sumaClientes / (double) dias));
        m.put("kpi.usuariosNuevos", String.valueOf(totalNuevos));

        // ---- Ingresos ----
        m.put("ing.hoy", soles(diario.getHoy()));
        if (diario.getVariacionPct() == null) {
            m.put("ing.vsAyer", "Sin ingreso ayer para comparar");
            m.put("ing.tono", "neutro");
        } else {
            boolean sube = diario.getVariacionPct().signum() >= 0;
            m.put("ing.vsAyer", (sube ? "\u25B2 " : "\u25BC ") + numero(diario.getVariacionPct().abs())
                    + "% vs ayer (" + soles(diario.getAyer()) + ")");
            m.put("ing.tono", sube ? "sube" : "baja");
        }
        m.put("ing.promedio", soles(promedio.getPromedioDiario()));
        m.put("ing.ticket", "Ticket promedio: " + soles(promedio.getTicketPromedio())
                + " por orden (" + promedio.getOrdenes() + " órdenes)");

        // ---- Productos vendidos ----
        m.put("prod.total", vendidos.getTotalUnidades() + " unidades en el periodo");
        m.put("ventas.vacio", vendidos.getTotalUnidades() == 0 ? "Sin ventas en el periodo" : "");

        List<ProductosVendidosDTO.Item> categorias = vendidos.getPorCategoria();
        long maxCategoria = categorias.stream().mapToLong(ProductosVendidosDTO.Item::getUnidades).max().orElse(1);
        for (int i = 0; i < categorias.size(); i++) {
            ProductosVendidosDTO.Item c = categorias.get(i);
            String k = "cat." + (i + 1) + ".";
            m.put(k + "nombre", c.getNombre());
            m.put(k + "detalle", c.getUnidades() + " u. · " + soles(c.getIngreso()));
            m.put(k + "barra", GraficoBarras.barraProgreso(
                    c.getUnidades() / (double) Math.max(1, maxCategoria), GraficoBarras.ROJO, 246, 4, ESCALA_BARRA));
        }
        for (int i = 0; i < top.size(); i++) {
            ProductosVendidosDTO.Item p = top.get(i);
            String k = "top." + (i + 1) + ".";
            m.put(k + "nombre", (i + 1) + ". " + p.getNombre());
            m.put(k + "detalle", p.getUnidades() + " u. · " + soles(p.getIngreso()));
        }

        // ---- Concentración de ingresos ----
        m.put("conc.resumen", "Los 5 principales concentran " + numero(conc.getTop5Pct())
                + "% de " + soles(conc.getTotalIngreso()));
        int fila = 0;
        for (ConcentracionIngresosDTO.Item p : conc.getProductos()) {
            fila++;
            filaConcentracion(m, fila, p.getNombre(), p.getPorcentaje(), p.getIngreso(), GraficoBarras.VERDE);
        }
        if (conc.getOtrosPct().signum() > 0) {
            fila++;
            filaConcentracion(m, fila, "Otros productos", conc.getOtrosPct(), conc.getOtrosIngreso(), GraficoBarras.GRIS);
        }

        // ---- Gráficos ----
        String textoMetrica = switch (met) {
            case "ordenes" -> "Órdenes";
            case "ingreso" -> "Ingreso (S/)";
            default -> "Unidades vendidas";
        };
        String textoAgrupar = switch (modo) {
            case "semana" -> "Por semana";
            case "mes" -> "Por mes";
            default -> "Por día";
        };
        m.put("tend.subtitulo", textoMetrica + " · " + textoAgrupar);

        List<String> etiquetasTendencia = new ArrayList<>();
        List<Number> valoresTendencia = new ArrayList<>();
        for (TendenciaPuntoDTO t : tendencia) {
            etiquetasTendencia.add(t.getEtiqueta());
            valoresTendencia.add(switch (met) {
                case "ordenes" -> (Number) t.getOrdenes();
                case "ingreso" -> (Number) t.getIngreso();
                default -> (Number) t.getUnidades();
            });
        }
        m.put("graf.tendencia", GraficoBarras.barras(etiquetasTendencia, valoresTendencia,
                GraficoBarras.ROJO, 544, 166, ESCALA_GRAFICO, !"ingreso".equals(met)));
        m.put("graf.frecuencia", GraficoBarras.barras(List.of(DIAS_SEMANA), clientesLista,
                GraficoBarras.VERDE, 252, 156, ESCALA_GRAFICO, true));
        m.put("graf.usuarios", GraficoBarras.barras(etiquetasDias, registrosLista,
                GraficoBarras.AMARILLO, 252, 156, ESCALA_GRAFICO, true));
        return m;
    }

    private void filaConcentracion(Map<String, Object> m, int n, String nombre, BigDecimal pct,
                                   BigDecimal ingreso, Color color) {
        String k = "conc." + n + ".";
        m.put(k + "nombre", nombre);
        m.put(k + "detalle", numero(pct) + "% · " + soles(ingreso));
        m.put(k + "barra", GraficoBarras.barraProgreso(pct.doubleValue() / 100.0, color, 546, 4, ESCALA_BARRA));
    }

    static String soles(BigDecimal n) {
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return "S/ " + f.format(n == null ? BigDecimal.ZERO : n);
    }

    static String numero(BigDecimal n) {
        if (n == null) return "0";
        BigDecimal s = n.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }
}