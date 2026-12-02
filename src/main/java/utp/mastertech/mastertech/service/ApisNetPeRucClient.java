package utp.mastertech.mastertech.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;
import utp.mastertech.mastertech.dto.RucResponseDto;
import utp.mastertech.mastertech.exception.ResourceNotFoundException;

@Service
public class ApisNetPeRucClient implements RucClient {

    @Value("${sunat.ruc.url}")
    private String url;

    @Value("${sunat.ruc.token:}")
    private String token;

    private final RestTemplate rest;

    public ApisNetPeRucClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(8000);
        this.rest = new RestTemplate(factory);
    }

    @Override
    public RucResponseDto consultar(String ruc) {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La consulta de RUC no está configurada");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        try {
            ResponseEntity<RucResponseDto> resp = rest.exchange(
                    url + "?numero={ruc}", HttpMethod.GET,
                    new HttpEntity<>(headers), RucResponseDto.class, ruc);
            RucResponseDto body = resp.getBody();
            if (body == null || body.getRazonSocial() == null) {
                throw new ResourceNotFoundException("RUC no encontrado: " + ruc);
            }
            return body;
        } catch (HttpClientErrorException e) {
            int code = e.getStatusCode().value();
            if (code == 404 || code == 422 || code == 400) {
                throw new ResourceNotFoundException("RUC no encontrado: " + ruc);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo consultar el RUC en este momento");
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo consultar el RUC en este momento");
        }
    }
}