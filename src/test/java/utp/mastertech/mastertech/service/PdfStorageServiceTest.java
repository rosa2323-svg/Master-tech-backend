package utp.mastertech.mastertech.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import utp.mastertech.mastertech.exception.StorageException;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PdfStorageServiceTest {

    private static final String PDF = "application/pdf";
    private static final byte[] CONTENIDO = {'%', 'P', 'D', 'F', '-', '1'};

    @Mock
    private SupabaseStorageService storage;

    private PdfStorageService servicio;

    @BeforeEach
    void setUp() {
        servicio = new PdfStorageService(storage, "Boletas", "Facturas", "Dashboards");
    }

    // ------------------------------------------------------------ guardar

    @Test
    void guardarBoleta_subeAlBucketBoletasConNombreFormateadoYSobrescribe() {
        boolean ok = servicio.guardarBoleta(12L, CONTENIDO);

        assertTrue(ok);
        verify(storage).subirArchivo("Boletas", "boleta-00000012.pdf", CONTENIDO, PDF, true);
    }

    @Test
    void guardarFactura_subeAlBucketFacturasConNombreFormateadoYSobrescribe() {
        boolean ok = servicio.guardarFactura(7L, CONTENIDO);

        assertTrue(ok);
        verify(storage).subirArchivo("Facturas", "factura-00000007.pdf", CONTENIDO, PDF, true);
    }

    @Test
    void guardarDashboard_incluyeRangoYSelloYNoSobrescribe() {
        boolean ok = servicio.guardarDashboard(
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), CONTENIDO);

        assertTrue(ok);
        ArgumentCaptor<String> nombre = ArgumentCaptor.forClass(String.class);
        verify(storage).subirArchivo(eq("Dashboards"), nombre.capture(), eq(CONTENIDO), eq(PDF), eq(false));
        assertTrue(nombre.getValue().startsWith("dashboard-2026-01-01_2026-01-31_"));
        assertTrue(nombre.getValue().endsWith(".pdf"));
    }

    @Test
    void guardarDashboard_sinFechasUsaRangoPorDefecto() {
        boolean ok = servicio.guardarDashboard(null, null, CONTENIDO);

        assertTrue(ok);
        ArgumentCaptor<String> nombre = ArgumentCaptor.forClass(String.class);
        verify(storage).subirArchivo(eq("Dashboards"), nombre.capture(), any(), eq(PDF), eq(false));
        assertTrue(nombre.getValue().startsWith("dashboard-"));
    }

    @Test
    void guardar_pdfVacioNoSeSube() {
        assertFalse(servicio.guardarBoleta(1L, new byte[0]));

        verify(storage, never()).subirArchivo(anyString(), anyString(), any(), anyString(), anyBoolean());
    }

    @Test
    void guardar_pdfNuloNoSeSube() {
        assertFalse(servicio.guardarFactura(1L, null));

        verify(storage, never()).subirArchivo(anyString(), anyString(), any(), anyString(), anyBoolean());
    }

    @Test
    void guardar_pdfMayorA5MbNoSeSube() {
        byte[] grande = new byte[5 * 1024 * 1024 + 1];

        assertFalse(servicio.guardarBoleta(1L, grande));

        verify(storage, never()).subirArchivo(anyString(), anyString(), any(), anyString(), anyBoolean());
    }

    @Test
    void guardar_pdfDeExactamente5MbSiSeSube() {
        byte[] limite = new byte[5 * 1024 * 1024];

        assertTrue(servicio.guardarBoleta(1L, limite));

        verify(storage).subirArchivo("Boletas", "boleta-00000001.pdf", limite, PDF, true);
    }

    @Test
    void guardar_siSupabaseFallaDevuelveFalseYNoLanzaExcepcion() {
        doThrow(new StorageException("Supabase caído"))
                .when(storage).subirArchivo(anyString(), anyString(), any(), anyString(), anyBoolean());

        assertDoesNotThrow(() -> {
            boolean ok = servicio.guardarBoleta(1L, CONTENIDO);
            assertFalse(ok);
        });
    }

    // ------------------------------------------------------------ leer

    @Test
    void leerBoleta_devuelveElPdfDelBucketBoletas() {
        when(storage.descargarArchivo("Boletas", "boleta-00000012.pdf")).thenReturn(Optional.of(CONTENIDO));

        Optional<byte[]> resultado = servicio.leerBoleta(12L);

        assertTrue(resultado.isPresent());
        assertArrayEquals(CONTENIDO, resultado.get());
    }

    @Test
    void leerFactura_devuelveElPdfDelBucketFacturas() {
        when(storage.descargarArchivo("Facturas", "factura-00000007.pdf")).thenReturn(Optional.of(CONTENIDO));

        Optional<byte[]> resultado = servicio.leerFactura(7L);

        assertTrue(resultado.isPresent());
        assertArrayEquals(CONTENIDO, resultado.get());
    }

    @Test
    void leerDashboard_usaElNombreRecibidoEnElBucketDashboards() {
        when(storage.descargarArchivo("Dashboards", "dashboard-x.pdf")).thenReturn(Optional.of(CONTENIDO));

        assertTrue(servicio.leerDashboard("dashboard-x.pdf").isPresent());
    }

    @Test
    void leerBoleta_siNoExisteDevuelveVacio() {
        when(storage.descargarArchivo("Boletas", "boleta-00000099.pdf")).thenReturn(Optional.empty());

        assertEquals(Optional.empty(), servicio.leerBoleta(99L));
    }
}