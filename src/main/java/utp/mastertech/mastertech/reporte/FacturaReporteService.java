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
import utp.mastertech.mastertech.model.Usuario;
import utp.mastertech.mastertech.model.Venta;
import utp.mastertech.mastertech.repository.VentaRepository;
import utp.mastertech.mastertech.service.VentaService;
import utp.mastertech.mastertech.service.PdfStorageService;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Service
public class FacturaReporteService {

    static final String PLANTILLA = "/reportes/factura_mastertech.jrxml";
    static final String SERIE = "F001";

    @Autowired
    private VentaRepository ventaRepository;
    @Autowired
    private PlatformTransactionManager transacciones;
    @Autowired
    private BoletaReporteService boletaReporteService;
    @Autowired
    private PdfStorageService pdfStorage;

    private volatile JasperReport plantillaCompilada;

    /** Solo el dueño puede ver su factura; una ajena responde 404. Si la compra fue boleta, 409. */
    public byte[] generarPdf(Long ventaId, String emailCliente) {
        BoletaReporteService.Boleta factura =
                new TransactionTemplate(transacciones).execute(s -> cargar(ventaId, emailCliente));

        Map<String, Object> parametros = new HashMap<>();
        parametros.put("DATOS", factura.datos());
        parametros.put(JRParameter.REPORT_LOCALE, new Locale("es", "PE"));
        try {
            JasperPrint impreso = JasperFillManager.fillReport(plantilla(), parametros,
                    new JRMapCollectionDataSource(factura.filas()));
            byte[] pdf = JasperExportManager.exportReportToPdf(impreso);
            pdfStorage.guardarFactura(ventaId, pdf);
            return pdf;
        } catch (JRException e) {
            throw new IllegalStateException("No se pudo generar la factura: " + e.getMessage(), e);
        }
    }

    private BoletaReporteService.Boleta cargar(Long ventaId, String emailCliente) {
        Venta venta = ventaRepository.findById(ventaId)
                .orElseThrow(() -> new ResourceNotFoundException("Venta no encontrada: " + ventaId));
        Usuario usuario = venta.getUsuario();
        if (usuario == null || emailCliente == null || !emailCliente.equalsIgnoreCase(usuario.getEmail())) {
            throw new ResourceNotFoundException("Venta no encontrada: " + ventaId);
        }
        if (VentaService.ANULADA.equals(venta.getEstado())) {
            throw new ConflictException("Esta compra fue anulada y no tiene factura.");
        }
        if (!"FACTURA".equals(venta.getTipoComprobante())) {
            throw new ConflictException("Esta compra se emitió con boleta, no tiene factura.");
        }

        // Mismos totales, IGV, monto en letras y filas que la boleta.
        BoletaReporteService.Boleta base = boletaReporteService.armar(venta);
        Map<String, Object> d = new LinkedHashMap<>(base.datos());
        d.put("fac.numero", SERIE + " - " + String.format("%08d", venta.getId()));
        d.put("cli.razonSocial", texto(venta.getRazonSocial()));
        d.put("cli.ruc", texto(venta.getRucCliente()));
        d.put("cli.direccionFiscal", texto(venta.getDireccionFiscal()));
        return new BoletaReporteService.Boleta(d, base.filas());
    }

    private static String texto(String s) {
        return s == null || s.isBlank() ? "-" : s.trim();
    }

    private JasperReport plantilla() {
        JasperReport p = plantillaCompilada;
        if (p == null) {
            synchronized (this) {
                p = plantillaCompilada;
                if (p == null) {
                    try (InputStream in = FacturaReporteService.class.getResourceAsStream(PLANTILLA)) {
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