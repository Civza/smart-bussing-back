package buss.smartbussingapi.Stripe;

import buss.smartbussingapi.Contrato.Contrato;
import buss.smartbussingapi.Contrato.ContratoRepository;
import buss.smartbussingapi.Contrato.EstadoContrato;
import buss.smartbussingapi.Contrato.PlanAnuncio;
import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Empresa.EmpresaRepository;
import buss.smartbussingapi.Lugar.Lugar;
import buss.smartbussingapi.Lugar.LugarRepository;
import com.stripe.Stripe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Real signed events through the controller, the guarded UPDATEs and the database. The key is a
// dummy: no call reaches Stripe, signature verification is local (HMAC with the webhook secret).
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "stripe.secret-key=sk_test_dummy",
        "stripe.webhook-secret=whsec_dummy",
        "stripe.success-url=https://sb.test/ok",
        "stripe.cancel-url=https://sb.test/cancel"
})
public class StripeWebhookIntegrationTest {

    private static final String WHSEC = "whsec_dummy";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ContratoRepository contratoRepository;

    @Autowired
    private LugarRepository lugarRepository;

    @Autowired
    private EmpresaRepository empresaRepository;

    @BeforeEach
    @AfterEach
    void limpiarBD() {
        contratoRepository.deleteAll();
        lugarRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    private Contrato contratoPendientePago(String sessionId) {
        Empresa empresa = new Empresa();
        empresa.setName("Tacos SA");
        empresa.setEmail(sessionId + "@test.com");
        empresaRepository.save(empresa);
        Lugar lugar = new Lugar();
        lugar.setName("Tacos Ruiz");
        lugar.setEmpresa(empresa);
        lugarRepository.save(lugar);
        Contrato contrato = new Contrato();
        contrato.setLugar(lugar);
        contrato.setPlan(PlanAnuncio.MENSUAL);
        contrato.setMonto(49900);
        contrato.setEstado(EstadoContrato.PENDIENTE_PAGO);
        contrato.setStripeSessionId(sessionId);
        return contratoRepository.save(contrato);
    }

    private static String evento(String tipo, String sessionId, int contratoId) {
        return ("{\"id\":\"evt_%s\",\"object\":\"event\",\"api_version\":\"%s\",\"type\":\"%s\","
                + "\"data\":{\"object\":{\"id\":\"%s\",\"object\":\"checkout.session\",\"payment_status\":\"%s\","
                + "\"payment_intent\":\"pi_it\",\"metadata\":{\"contrato_id\":\"%d\"}}}}")
                .formatted(sessionId, Stripe.API_VERSION, tipo, sessionId,
                        tipo.endsWith("completed") ? "paid" : "unpaid", contratoId);
    }

    private static String firma(String payload) throws Exception {
        long t = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WHSEC.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "t=" + t + ",v1=" + HexFormat.of().formatHex(
                mac.doFinal((t + "." + payload).getBytes(StandardCharsets.UTF_8)));
    }

    private void enviar(String payload, String firma, int esperado) throws Exception {
        mockMvc.perform(post("/api/v1/stripe/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", firma)
                        .content(payload))
                .andExpect(status().is(esperado));
    }

    @Test
    void completedEventActivatesOnceEvenWhenDeliveredTwice() throws Exception {
        Contrato contrato = contratoPendientePago("cs_test_it1");
        String payload = evento("checkout.session.completed", "cs_test_it1", contrato.getIdContrato());

        enviar(payload, firma(payload), 200);
        Contrato activo = contratoRepository.findById(contrato.getIdContrato()).orElseThrow();
        enviar(payload, firma(payload), 200);
        Contrato despues = contratoRepository.findById(contrato.getIdContrato()).orElseThrow();

        assertEquals(EstadoContrato.ACTIVO, activo.getEstado());
        assertNotNull(activo.getFechaInicio());
        assertEquals(activo.getFechaInicio().plusMonths(1), activo.getFechaFin());
        assertEquals("pi_it", activo.getStripePaymentIntentId());
        // The duplicate did not move the dates.
        assertEquals(activo.getFechaFin(), despues.getFechaFin());
    }

    @Test
    void expiredEventCancelsPendingContract() throws Exception {
        Contrato contrato = contratoPendientePago("cs_test_it2");
        String payload = evento("checkout.session.expired", "cs_test_it2", contrato.getIdContrato());

        enviar(payload, firma(payload), 200);

        assertEquals(EstadoContrato.CANCELADO,
                contratoRepository.findById(contrato.getIdContrato()).orElseThrow().getEstado());
    }

    @Test
    void badSignatureIsRejectedAndChangesNothing() throws Exception {
        Contrato contrato = contratoPendientePago("cs_test_it3");
        String payload = evento("checkout.session.completed", "cs_test_it3", contrato.getIdContrato());

        enviar(payload, "t=1,v1=deadbeef", 400);

        assertEquals(EstadoContrato.PENDIENTE_PAGO,
                contratoRepository.findById(contrato.getIdContrato()).orElseThrow().getEstado());
    }
}
