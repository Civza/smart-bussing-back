package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Usuario.RoleAuthorizationService;
import buss.smartbussingapi.commons.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/contrato")
public class ContratoController {

    private final ContratoService contratoService;
    private final RoleAuthorizationService roleAuthorizationService;

    public ContratoController(ContratoService contratoService, RoleAuthorizationService roleAuthorizationService) {
        this.contratoService = contratoService;
        this.roleAuthorizationService = roleAuthorizationService;
    }

    @PostMapping("/{id_contrato}/aprobar")
    @ResponseStatus(HttpStatus.OK)
    public ApiResponse<AprobacionResponse> aprobar(
            // The email comes from the verified token; the old X-User-Email header could be forged.
            @AuthenticationPrincipal(expression = "claims['email']") String userEmail,
            @PathVariable("id_contrato") int idContrato) {
        roleAuthorizationService.requireAdmin(userEmail);
        return new ApiResponse<>("Contrato aprobado; enlace de pago generado", contratoService.aprobar(idContrato), null);
    }
}
