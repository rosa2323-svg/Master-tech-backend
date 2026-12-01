package utp.mastertech.mastertech.reporte;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import utp.mastertech.mastertech.exception.ConflictException;
import utp.mastertech.mastertech.exception.ResourceNotFoundException;
import utp.mastertech.mastertech.model.DetalleVenta;
import utp.mastertech.mastertech.model.Producto;
import utp.mastertech.mastertech.model.Usuario;
import utp.mastertech.mastertech.model.Venta;
import utp.mastertech.mastertech.repository.VentaRepository;
import utp.mastertech.mastertech.service.VentaService;
import utp.mastertech.mastertech.service.PdfStorageService;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class BoletaReporteService {

    static final String PLANTILLA = "/reportes/boleta_mastertech.jrxml";
    static final String SERIE = "B001";

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final BigDecimal IGV_FACTOR = new BigDecimal("1.18");

    @Autowired
    private VentaRepository ventaRepository;
    @Autowired
    private PlatformTransactionManager transacciones;
    @Autowired
    private PdfStorageService pdfStorage;

    private volatile JasperReport plantillaCompilada;

    /** Datos ya "planos": se leen en una transacción corta y luego se renderiza sin ella. */
    record Boleta(Map<String, Object> datos, List<Map<String, ?>> filas) {
    }

    /** Solo el dueño de la compra puede ver su boleta; una ajena responde 404, como el seguimiento. */
    public byte[] generarPdf(Long ventaId, String emailCliente) {
        Boleta boleta = new TransactionTemplate(transacciones).execute(s -> cargar(ventaId, emailCliente));

        Map<String, Object> parametros = new HashMap<>();
        parametros.put("DATOS", boleta.datos());
        parametros.put(JRParameter.REPORT_LOCALE, new Locale("es", "PE"));
        try {
            JasperPrint impreso = JasperFillManager.fillReport(plantilla(), parametros,
                    new JRMapCollectionDataSource(boleta.filas()));
            byte[] pdf = JasperExportManager.exportReportToPdf(impreso);
            pdfStorage.guardarBoleta(ventaId, pdf);
            return pdf;
        } catch (JRException e) {
            throw new IllegalStateException("No se pudo generar la boleta: " + e.getMessage(), e);
        }
    }

    private Boleta cargar(Long ventaId, String emailCliente) {
        Venta venta = ventaRepository.findById(ventaId)
                .orElseThrow(() -> new ResourceNotFoundException("Venta no encontrada: " + ventaId));
        Usuario usuario = venta.getUsuario();
        if (usuario == null || emailCliente == null || !emailCliente.equalsIgnoreCase(usuario.getEmail())) {
            throw new ResourceNotFoundException("Venta no encontrada: " + ventaId);
        }
        return armar(venta);
    }

    /** Convierte la venta en textos y filas. No toca la base ni Jasper. */
    Boleta armar(Venta venta) {
        if (VentaService.ANULADA.equals(venta.getEstado())) {
            throw new ConflictException("Esta compra fue anulada y no tiene boleta.");
        }
        Usuario u = venta.getUsuario();

        // OJO: venta.total es solo la suma de los productos; el envío se guarda aparte.
        BigDecimal productos = venta.getTotal() == null ? BigDecimal.ZERO : venta.getTotal();
        BigDecimal envio = venta.getCostoEnvio() == null ? BigDecimal.ZERO : venta.getCostoEnvio();
        BigDecimal total = productos.add(envio);
        // Los precios ya incluyen IGV: la base imponible es total / 1.18
        BigDecimal opGravada = total.divide(IGV_FACTOR, 2, RoundingMode.HALF_UP);
        BigDecimal igv = total.setScale(2, RoundingMode.HALF_UP).subtract(opGravada);

        Map<String, Object> d = new LinkedHashMap<>();
        d.put("comp.numero", SERIE + " - " + String.format("%08d", venta.getId()));
        d.put("cli.nombre", u.getNombre());
        d.put("cli.dni", textoOGuion(u.getDni()));
        d.put("cli.direccion", textoOGuion(u.getDireccion()));
        d.put("cli.telefono", textoOGuion(u.getNumeroTelefono()));
        d.put("venta.fecha", venta.getFecha() == null ? "-" : venta.getFecha()
                .atZone(ZoneId.systemDefault()).withZoneSameInstant(LIMA).format(FECHA));
        d.put("venta.metodoPago", "Tarjeta (Stripe)");
        d.put("venta.moneda", "Soles (PEN)");
        d.put("venta.estado", "PAGADO");
        d.put("tot.opGravada", DashboardReporteService.soles(opGravada));
        d.put("tot.igv", DashboardReporteService.soles(igv));
        d.put("tot.descuento", DashboardReporteService.soles(BigDecimal.ZERO));
        d.put("tot.total", DashboardReporteService.soles(total));
        d.put("tot.letras", NumeroALetras.soles(total));

        List<Map<String, ?>> filas = new ArrayList<>();
        List<DetalleVenta> detalles = new ArrayList<>(venta.getDetalles() == null ? List.of() : venta.getDetalles());
        detalles.sort(Comparator.comparing(DetalleVenta::getId, Comparator.nullsLast(Comparator.<Long>naturalOrder())));
        int n = 0;
        for (DetalleVenta det : detalles) {
            Producto p = det.getProducto();
            n++;
            filas.add(fila(n,
                    p == null ? "Producto" : p.getNombre(),
                    p == null ? "-" : textoOGuion(p.getMarca()),
                    String.valueOf(det.getCantidad()),
                    det.getPrecioUnitario(), det.getSubtotal()));
        }
        if (envio.signum() > 0) {
            // El envío va como una fila más para que las filas sumen exactamente el total
            filas.add(fila(++n, "Costo de envío", "", "1", envio, envio));
        }
        return new Boleta(d, filas);
    }

    private static Map<String, Object> fila(int numero, String descripcion, String marca, String cantidad,
                                            BigDecimal precio, BigDecimal importe) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("numero", String.valueOf(numero));
        f.put("descripcion", descripcion);
        f.put("marca", marca);
        f.put("cantidad", cantidad);
        f.put("precio", DashboardReporteService.soles(precio));
        f.put("importe", DashboardReporteService.soles(importe));
        return f;
    }

    private static String textoOGuion(String s) {
        return s == null || s.isBlank() ? "-" : s.trim();
    }

    private JasperReport plantilla() {
        JasperReport p = plantillaCompilada;
        if (p == null) {
            synchronized (this) {
                p = plantillaCompilada;
                if (p == null) {
                    try (InputStream in = BoletaReporteService.class.getResourceAsStream(PLANTILLA)) {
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
}