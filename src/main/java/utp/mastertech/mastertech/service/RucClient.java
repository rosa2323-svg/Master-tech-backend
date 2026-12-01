package utp.mastertech.mastertech.service;

import utp.mastertech.mastertech.dto.RucResponseDto;

public interface RucClient {
    RucResponseDto consultar(String ruc);
}