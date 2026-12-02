package utp.mastertech.mastertech.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import utp.mastertech.mastertech.dto.CotizacionDTO;
import utp.mastertech.mastertech.dto.EntregaRequest;
import utp.mastertech.mastertech.dto.VentaDTO;
import utp.mastertech.mastertech.exception.ApiExceptionHandler;
import utp.mastertech.mastertech.exception.ConflictException;
import utp.mastertech.mastertech.exception.StockInsuficienteException;
import utp.mastertech.mastertech.dto.PuntoRepartoDTO;
import utp.mastertech.mastertech.mapper.EnvioMapper;
import utp.mastertech.mastertech.mapper.VentaMapper;
import utp.mastertech.mastertech.model.PuntoReparto;
import utp.mastertech.mastertech.model.Venta;
import utp.mastertech.mastertech.service.PedidoService;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PedidoRestControllerTest {

    @Mock
    private PedidoService pedidoService;
    @Mock
    private VentaMapper ventaMapper;
    @Mock
    private EnvioMapper envioMapper;

    @InjectMocks
    private PedidoRestController controller;

    private MockMvc mvc;
    private final UsuarioPrincipal ana = new UsuarioPrincipal();

    /** Autenticación de prueba: el controlador solo usa authentication.getName(). */
    private static class UsuarioPrincipal extends UsernamePasswordAuthenticationToken {
        UsuarioPrincipal() {
            super("ana@x.com", null);
        }
    }

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void checkoutDevuelveLosDatosParaMontarElPagoIncrustado() throws Exception {
        when(pedidoService.crearCheckout(eq("ana@x.com"), anyList(), eq("DOMICILIO"), any(EntregaRequest.class), isNull(), any(), any()))
                .thenReturn(new utp.mastertech.mastertech.dto.CheckoutEmbebidoDTO("cs_secret_abc", "pk_test_1", 1790000000L));

        String cuerpo = mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}],\"entrega\":{\"direccion\":\"Av. Arequipa 123\",\"latitud\":-12.085,\"longitud\":-77.035}}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(cuerpo.contains("\"clientSecret\":\"cs_secret_abc\""));
        assertTrue(cuerpo.contains("\"publishableKey\":\"pk_test_1\""));
        assertTrue(cuerpo.contains("\"expiraEn\":1790000000"));
    }

    @Test
    void checkoutConCarritoVacioDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[],\"entrega\":{\"direccion\":\"Av. Arequipa 123\",\"latitud\":-12.085,\"longitud\":-77.035}}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(pedidoService);
    }

    @Test
    void checkoutConCantidadCeroDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":0}],\"entrega\":{\"direccion\":\"Av. Arequipa 123\",\"latitud\":-12.085,\"longitud\":-77.035}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void checkoutSinStockDevuelve409() throws Exception {
        when(pedidoService.crearCheckout(eq("ana@x.com"), anyList(), eq("DOMICILIO"), any(EntregaRequest.class), isNull(), any(), any()))
                .thenThrow(new StockInsuficienteException(List.of("Solo hay 1 unidades disponibles de \"Mouse\".")));

        mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":5}],\"entrega\":{\"direccion\":\"Av. Arequipa 123\",\"latitud\":-12.085,\"longitud\":-77.035}}"))
                .andExpect(status().isConflict());
    }

    @Test
    void checkoutSinEntregaDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(pedidoService);
    }

    @Test
    void checkoutSinCoberturaDevuelve400ConElMensaje() throws Exception {
        when(pedidoService.crearCheckout(eq("ana@x.com"), anyList(), eq("DOMICILIO"), any(EntregaRequest.class), isNull(), any(), any()))
                .thenThrow(new IllegalArgumentException("Todavía no llegamos a esa dirección."));

        String cuerpo = mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}],\"entrega\":{\"direccion\":\"Av. Arequipa 123\",\"latitud\":-12.085,\"longitud\":-77.035}}"))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();

        assertTrue(cuerpo.contains("Todavía no llegamos a esa dirección."));
    }

    @Test
    void cotizarDevuelveCostoYFechas() throws Exception {
        CotizacionDTO dto = new CotizacionDTO();
        dto.setCubierto(true);
        dto.setCostoEnvio(new BigDecimal("12.00"));
        dto.setSedeNombre("Almacén Sur");
        when(pedidoService.cotizar(anyList(), eq("DOMICILIO"), any(BigDecimal.class), any(BigDecimal.class), isNull())).thenReturn(dto);

        String cuerpo = mvc.perform(post("/api/v1/pedidos/cotizar")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}],\"latitud\":-12.085,\"longitud\":-77.035}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(cuerpo.contains("\"cubierto\":true"));
        assertTrue(cuerpo.contains("Almacén Sur"));
    }

    @Test
    void cotizarSinUbicacionDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pedidos/cotizar")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}]}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(pedidoService);
    }

    @Test
    void checkoutParaRecojoNoNecesitaDireccion() throws Exception {
        when(pedidoService.crearCheckout(eq("ana@x.com"), anyList(), eq("RECOJO"), isNull(), eq(3L), any(), any()))
                .thenReturn(new utp.mastertech.mastertech.dto.CheckoutEmbebidoDTO("cs_secret_recojo", "pk_test_1", 1790000000L));

        String cuerpo = mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}],\"tipoEntrega\":\"RECOJO\",\"puntoRepartoId\":3}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(cuerpo.contains("\"clientSecret\":\"cs_secret_recojo\""));
    }

    @Test
    void checkoutParaRecojoSinSedeDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pedidos/checkout")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}],\"tipoEntrega\":\"RECOJO\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(pedidoService);
    }

    @Test
    void puntosDeRecojoSeListanParaElCliente() throws Exception {
        PuntoReparto sede = new PuntoReparto();
        PuntoRepartoDTO dto = new PuntoRepartoDTO();
        dto.setNombre("Almacén Sur");
        when(pedidoService.puntosRecojo()).thenReturn(List.of(sede));
        when(envioMapper.toDTO(sede)).thenReturn(dto);

        String cuerpo = mvc.perform(get("/api/v1/pedidos/puntos-recojo").principal(ana))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(cuerpo.contains("Almacén Sur"));
    }

    @Test
    void cotizarRecojoNoNecesitaUbicacion() throws Exception {
        CotizacionDTO dto = new CotizacionDTO();
        dto.setCubierto(true);
        dto.setTipoEntrega("RECOJO");
        when(pedidoService.cotizar(anyList(), eq("RECOJO"), isNull(), isNull(), eq(3L))).thenReturn(dto);

        mvc.perform(post("/api/v1/pedidos/cotizar")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productoId\":1,\"cantidad\":2}],\"tipoEntrega\":\"RECOJO\",\"puntoRepartoId\":3}"))
                .andExpect(status().isOk());
    }

    @Test
    void confirmarDevuelveLaVentaRegistrada() throws Exception {
        Venta venta = new Venta();
        VentaDTO dto = new VentaDTO();
        dto.setNumeroOrden("MT-ABC1234");
        when(pedidoService.confirmar("ana@x.com", "cs_1")).thenReturn(venta);
        when(ventaMapper.toDTO(venta)).thenReturn(dto);

        String cuerpo = mvc.perform(post("/api/v1/pedidos/confirmar")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"cs_1\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(cuerpo.contains("MT-ABC1234"));
    }

    @Test
    void confirmarSinSessionIdDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pedidos/confirmar")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(pedidoService);
    }

    @Test
    void confirmarPagoPendienteDevuelve409() throws Exception {
        when(pedidoService.confirmar("ana@x.com", "cs_1"))
                .thenThrow(new ConflictException("El pago todavía no figura como completado."));

        mvc.perform(post("/api/v1/pedidos/confirmar")
                        .principal(ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"cs_1\"}"))
                .andExpect(status().isConflict());
    }
}
