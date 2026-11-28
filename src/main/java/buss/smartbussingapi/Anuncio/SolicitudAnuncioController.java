package buss.smartbussingapi.Anuncio;

import buss.smartbussingapi.commons.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/anuncio")
public class SolicitudAnuncioController {

    private final SolicitudAnuncioService solicitudAnuncioService;

    public SolicitudAnuncioController(SolicitudAnuncioService solicitudAnuncioService) {
        this.solicitudAnuncioService = solicitudAnuncioService;
    }

    @PostMapping("/solicitud")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SolicitudAnuncioResponse> registrarSolicitud(@RequestBody SolicitudAnuncioDTO solicitud) {
        return new ApiResponse<>("Solicitud de anuncio registrada",
                solicitudAnuncioService.registrarSolicitud(solicitud), null);
    }
}
