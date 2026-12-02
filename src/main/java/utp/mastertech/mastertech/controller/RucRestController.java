package utp.mastertech.mastertech.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import utp.mastertech.mastertech.dto.RucResponseDto;
import utp.mastertech.mastertech.service.RucService;

@RestController
@RequestMapping("/api/v1/ruc")
public class RucRestController {

    private final RucService rucService;

    public RucRestController(RucService rucService) {
        this.rucService = rucService;
    }

    @GetMapping("/{ruc}")
    public RucResponseDto consultar(@PathVariable String ruc) {
        return rucService.consultarYValidar(ruc);
    }
}