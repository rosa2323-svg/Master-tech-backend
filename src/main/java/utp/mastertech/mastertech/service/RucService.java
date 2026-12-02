package utp.mastertech.mastertech.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import utp.mastertech.mastertech.dto.RucResponseDto;

@Service
public class RucService {

    private static final int[] PESOS = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};

    private final RucClient rucClient;

    public RucService(RucClient rucClient) {
        this.rucClient = rucClient;
    }

    /** Formato: 11 dígitos, empieza con 10 o 20 y el dígito verificador cuadra. */
    public static boolean formatoValido(String ruc) {
        if (ruc == null || !ruc.matches("^(10|20)\\d{9}$")) {
            return false;
        }
        int suma = 0;
        for (int i = 0; i < 10; i++) {
            suma += (ruc.charAt(i) - '0') * PESOS[i];
        }
        int digito = 11 - (suma % 11);
        if (digito == 10) digito = 0;
        if (digito == 11) digito = 1;
        return digito == (ruc.charAt(10) - '0');
    }

    /** Consulta el RUC y lo valida. Lanza 400 con un mensaje claro si no puede facturarse. */
    public RucResponseDto consultarYValidar(String ruc) {
        if (!formatoValido(ruc)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El RUC no es válido: debe tener 11 dígitos y empezar con 10 o 20");
        }
        RucResponseDto datos = rucClient.consultar(ruc);

        if (!"ACTIVO".equalsIgnoreCase(datos.getEstado())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El RUC no está activo en SUNAT (estado: " + datos.getEstado() + ")");
        }
        if (!"HABIDO".equalsIgnoreCase(datos.getCondicion())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El RUC no tiene condición HABIDO en SUNAT (condición: " + datos.getCondicion() + ")");
        }
        datos.setRazonSocial(datos.getRazonSocial() == null ? null : datos.getRazonSocial().trim());
        datos.setDireccion(datos.getDireccion() == null ? null : datos.getDireccion().trim());
        return datos;
    }
}