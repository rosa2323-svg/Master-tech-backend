package utp.mastertech.mastertech.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Guarda y lee en Supabase Storage los PDF de boletas, facturas y reportes del dashboard.
 * Guardar NUNCA lanza excepción: si Supabase falla, el usuario igual recibe su PDF y el error queda en el log.
 */
@Service
public class PdfStorageService {

    private static final Logger log = LoggerFactory.getLogger(PdfStorageService.class);

    private static final String PDF = "application/pdf";
    private static final long MAX_BYTES = 5L * 1024 * 1024; // mismo límite que los buckets
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter SELLO = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final SupabaseStorageService storage;
    private final String bucketBoletas;
    private final String bucketFacturas;
    private final String bucketDashboards;

    public PdfStorageService(
            SupabaseStorageService storage,
            @Value("${supabase.bucket.boletas}") String bucketBoletas,
            @Value("${supabase.bucket.facturas}") String bucketFacturas,
            @Value("${supabase.bucket.dashboards}") String bucketDashboards) {
        this.storage = storage;
        this.bucketBoletas = bucketBoletas;
        this.bucketFacturas = bucketFacturas;
        this.bucketDashboards = bucketDashboards;
    }

    // ---------------------------------------------------------------- guardar

    /** boleta-{ventaId}.pdf: una por venta, si se vuelve a generar se reemplaza. */
    public boolean guardarBoleta(Long ventaId, byte[] pdf) {
        return guardar(bucketBoletas, nombreBoleta(ventaId), pdf, true);
    }

    /** factura-{ventaId}.pdf: una por venta, si se vuelve a generar se reemplaza. */
    public boolean guardarFactura(Long ventaId, byte[] pdf) {
        return guardar(bucketFacturas, nombreFactura(ventaId), pdf, true);
    }

    /** dashboard-{desde}_{hasta}_{fecha-hora}.pdf: cada reporte es una foto del momento, no se reemplaza. */
    public boolean guardarDashboard(LocalDate desde, LocalDate hasta, byte[] pdf) {
        LocalDate fin = hasta != null ? hasta : LocalDate.now();
        LocalDate ini = desde != null ? desde : fin.minusDays(29);
        String nombre = "dashboard-" + ini + "_" + fin + "_" + LocalDateTime.now(LIMA).format(SELLO) + ".pdf";
        return guardar(bucketDashboards, nombre, pdf, false);
    }

    // ---------------------------------------------------------------- leer

    public Optional<byte[]> leerBoleta(Long ventaId) {
        return storage.descargarArchivo(bucketBoletas, nombreBoleta(ventaId));
    }

    public Optional<byte[]> leerFactura(Long ventaId) {
        return storage.descargarArchivo(bucketFacturas, nombreFactura(ventaId));
    }

    public Optional<byte[]> leerDashboard(String nombreArchivo) {
        return storage.descargarArchivo(bucketDashboards, nombreArchivo);
    }

    // ---------------------------------------------------------------- internos

    private boolean guardar(String bucket, String nombre, byte[] pdf, boolean sobrescribir) {
        if (pdf == null || pdf.length == 0) {
            log.warn("No se guarda '{}': el PDF está vacío", nombre);
            return false;
        }
        if (pdf.length > MAX_BYTES) {
            log.warn("No se guarda '{}': pesa {} bytes y el bucket admite 5 MB", nombre, pdf.length);
            return false;
        }
        try {
            storage.subirArchivo(bucket, nombre, pdf, PDF, sobrescribir);
            log.info("PDF '{}' guardado en el bucket '{}'", nombre, bucket);
            return true;
        } catch (RuntimeException e) {
            log.error("No se pudo guardar '{}' en el bucket '{}': {}", nombre, bucket, e.getMessage());
            return false;
        }
    }

    private static String nombreBoleta(Long ventaId) {
        return "boleta-" + String.format("%08d", ventaId) + ".pdf";
    }

    private static String nombreFactura(Long ventaId) {
        return "factura-" + String.format("%08d", ventaId) + ".pdf";
    }
}