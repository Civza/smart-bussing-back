package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Reporte.ReporteRutaRepository;
import buss.smartbussingapi.Usuario.Rol;
import buss.smartbussingapi.Usuario.UsuarioRepository;
import buss.smartbussingapi.security.AuthTestSupport;
import buss.smartbussingapi.security.JwtTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Access matrix for the payment endpoints. Stripe keys are never set in tests, so these cover the
// guards in front of the payment flow, not Stripe itself.
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class ContratoControllerIntegrationTest {

    private static final String APROBAR_INEXISTENTE = "/api/v1/contrato/999999/aprobar";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private ReporteRutaRepository reporteRutaRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

    private AuthTestSupport auth;

    @BeforeEach
    @AfterEach
    void limpiarUsuarios() {
        auth = new AuthTestSupport(usuarioRepository, reporteRutaRepository, jwtTokenService);
        auth.deleteAllUsers();
    }

    @Test
    void approveWithoutTokenIs401() throws Exception {
        mockMvc.perform(post(APROBAR_INEXISTENTE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void approveWithSpoofedXUserEmailHeaderIs401() throws Exception {
        auth.createUser("admin@test.com", Rol.ADMIN);

        mockMvc.perform(post(APROBAR_INEXISTENTE).header("X-User-Email", "admin@test.com"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void approveAsUserIs403() throws Exception {
        String token = auth.bearer(auth.createUser("user@test.com", Rol.USER));

        mockMvc.perform(post(APROBAR_INEXISTENTE).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden());
    }

    @Test
    void approveAsAdminPassesSecurityAndReachesTheService() throws Exception {
        String token = auth.bearer(auth.createUser("admin@test.com", Rol.ADMIN));

        // 404 comes from ContratoService: security let the admin through, the contract just doesn't exist.
        mockMvc.perform(post(APROBAR_INEXISTENTE).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.info").value("Not found"));
    }

    @Test
    void webhookNeedsNoJwtAndReachesSignatureCheck() throws Exception {
        // 503 comes from StripeCheckoutService (no webhook secret in tests), not from Spring Security.
        mockMvc.perform(post("/api/v1/stripe/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "t=1,v1=abc")
                        .content("{\"id\":\"evt_1\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").exists());
    }
}
