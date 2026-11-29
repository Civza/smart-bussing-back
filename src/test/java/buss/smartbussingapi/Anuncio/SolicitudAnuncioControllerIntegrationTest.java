package buss.smartbussingapi.Anuncio;

import buss.smartbussingapi.Contrato.Contrato;
import buss.smartbussingapi.Contrato.ContratoRepository;
import buss.smartbussingapi.Contrato.EstadoContrato;
import buss.smartbussingapi.Contrato.PlanAnuncio;
import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Empresa.EmpresaRepository;
import buss.smartbussingapi.Lugar.LugarRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class SolicitudAnuncioControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LugarRepository lugarRepository;

    @Autowired
    private EmpresaRepository empresaRepository;

    @Autowired
    private ContratoRepository contratoRepository;

    // Also after each test: other suites call lugarRepository.deleteAll(), which the contrato FK would block.
    @BeforeEach
    @AfterEach
    public void limpiarBD() {
        // FK order: contrato -> lugar -> empresa.
        contratoRepository.deleteAll();
        lugarRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    void shouldRegistrarSolicitudAndReturn201() throws Exception {
        String jsonBody = """
                {
                    "empresa": {
                        "nombre": "Tacos SA",
                        "email": "tacos@test.com",
                        "contacto_nombre": "Ana Lopez",
                        "telefono": "6461234567",
                        "sitio_web": "https://tacos.mx",
                        "logo_url": "https://cdn.test/logo.png"
                    },
                    "lugar": {
                        "nombre": "Tacos Ruiz",
                        "tipo": "Restaurante",
                        "telefono": "6467654321",
                        "descripcion": "Tacos de pescado",
                        "direccion": "Av. Ruiz 123",
                        "url_fotos": ["https://cdn.test/1.jpg", "https://cdn.test/2.jpg"]
                    },
                    "plan": "TRIMESTRAL"
                }
                """;

        mockMvc.perform(post("/api/v1/anuncio/solicitud")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.info").value("Solicitud de anuncio registrada"))
                .andExpect(jsonPath("$.response.id_empresa").exists())
                .andExpect(jsonPath("$.response.lugar_id").exists())
                .andExpect(jsonPath("$.response.id_contrato").exists());

        Empresa empresa = empresaRepository.findByEmail("tacos@test.com").orElseThrow();
        assertEquals("https://cdn.test/logo.png", empresa.getLogoUrl());
        assertEquals("Ana Lopez", empresa.getContactoNombre());
        assertEquals(1, lugarRepository.count());

        // Price comes from config (stripe.precio.trimestral in application-test.properties), never the client.
        Contrato contrato = contratoRepository.findAll().get(0);
        assertEquals(EstadoContrato.PENDIENTE_APROBACION, contrato.getEstado());
        assertEquals(PlanAnuncio.TRIMESTRAL, contrato.getPlan());
        assertEquals(129900, contrato.getMonto());
    }

    @Test
    void shouldReturn400WhenEmpresaEmailMissing() throws Exception {
        String jsonBody = """
                {
                    "empresa": { "nombre": "Tacos SA" },
                    "lugar": { "nombre": "Tacos Ruiz", "telefono": "6467654321", "descripcion": "Tacos" },
                    "plan": "MENSUAL"
                }
                """;

        mockMvc.perform(post("/api/v1/anuncio/solicitud")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }
}
