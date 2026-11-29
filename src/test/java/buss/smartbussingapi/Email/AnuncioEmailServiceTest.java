package buss.smartbussingapi.Email;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;
import buss.smartbussingapi.Contrato.ContratoActivado;
import buss.smartbussingapi.Contrato.ContratoAprobado;
import buss.smartbussingapi.Contrato.PlanAnuncio;
import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.core.net.RequestOptions;
import com.resend.services.batch.Batch;
import com.resend.services.batch.model.CreateBatchEmailsResponse;
import com.resend.services.emails.model.CreateEmailOptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AnuncioEmailServiceTest {

    private static final String FROM = "Smart Bussing <no-reply@test.mx>";

    @Mock
    private Resend resend;

    @Mock
    private Batch batch;

    @BeforeEach
    void setUp() {
        when(resend.batch()).thenReturn(batch);
    }

    private static SolicitudAnuncioRegistrada solicitud() {
        return new SolicitudAnuncioRegistrada(15, "Tacos SA", "tacos@mail.com", null,
                "6461234567", "Tacos Ruiz", "Restaurante", null);
    }

    private AnuncioEmailService service(String apiKey, String teamEmail) {
        return new AnuncioEmailService(apiKey.isBlank() ? null : resend, FROM, teamEmail);
    }

    @SuppressWarnings("unchecked")
    private List<CreateEmailOptions> enviados(ArgumentCaptor<RequestOptions> options) throws ResendException {
        ArgumentCaptor<List<CreateEmailOptions>> correos = ArgumentCaptor.forClass(List.class);
        verify(batch).send(correos.capture(), options.capture());
        return correos.getValue();
    }

    @Test
    void solicitudSendsConfirmAndTeamEmailsButNotPaymentRequested() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenReturn(new CreateBatchEmailsResponse());

        service("re_test", "equipo@smartbussing.mx").onSolicitudRegistrada(solicitud());

        ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
        List<CreateEmailOptions> correos = enviados(options);
        assertEquals(2, correos.size());
        assertEquals("user_confirm", correos.get(0).getTemplate().getId());
        assertEquals(List.of("tacos@mail.com"), correos.get(0).getTo());
        assertEquals("sb_team", correos.get(1).getTemplate().getId());
        assertEquals(List.of("equipo@smartbussing.mx"), correos.get(1).getTo());
        assertEquals(FROM, correos.get(0).getFrom());
        assertEquals("solicitud-anuncio/15", options.getValue().getIdempotencyKey());
    }

    @Test
    void nullOptionalValuesAreSentAsEmptyStrings() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenReturn(new CreateBatchEmailsResponse());

        service("re_test", "equipo@smartbussing.mx").onSolicitudRegistrada(solicitud());

        var variables = enviados(ArgumentCaptor.forClass(RequestOptions.class)).get(0).getTemplate().getVariables();
        assertEquals("", variables.get("CONTACTO_NOMBRE"));
        assertEquals("", variables.get("LUGAR_DIRECCION"));
        assertEquals("15", variables.get("SOLICITUD_ID"));
        assertEquals("Tacos SA", variables.get("EMPRESA_NOMBRE"));
    }

    @Test
    void blankTeamEmailSendsOnlyCompanyEmails() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenReturn(new CreateBatchEmailsResponse());

        service("re_test", " ").onSolicitudRegistrada(solicitud());

        assertEquals(1, enviados(ArgumentCaptor.forClass(RequestOptions.class)).size());
    }

    @Test
    void contratoAprobadoSendsPaymentRequestedWithCheckoutLink() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenReturn(new CreateBatchEmailsResponse());
        // 2026-11-29T22:30Z = 29/11/2026 14:30 in Ensenada (UTC-8)
        ContratoAprobado aprobado = new ContratoAprobado(7, solicitud(), PlanAnuncio.TRIMESTRAL, 129900,
                "https://checkout.stripe.com/c/pay/cs_test_123", Instant.parse("2026-11-29T22:30:00Z"));

        service("re_test", "equipo@smartbussing.mx").onContratoAprobado(aprobado);

        ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
        List<CreateEmailOptions> correos = enviados(options);
        assertEquals(1, correos.size());
        assertEquals("payment_requested", correos.get(0).getTemplate().getId());
        assertEquals(List.of("tacos@mail.com"), correos.get(0).getTo());
        var variables = correos.get(0).getTemplate().getVariables();
        assertEquals("https://checkout.stripe.com/c/pay/cs_test_123", variables.get("CHECKOUT_URL"));
        assertEquals("TRIMESTRAL", variables.get("PLAN"));
        assertEquals("$1,299.00 MXN", variables.get("MONTO"));
        assertEquals("29/11/2026 14:30", variables.get("LINK_EXPIRA"));
        assertEquals("Tacos Ruiz", variables.get("LUGAR_NOMBRE"));
        assertEquals("contrato-pago/7", options.getValue().getIdempotencyKey());
    }

    @Test
    void contratoActivadoSendsApplicationApprovedWithLocalDates() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenReturn(new CreateBatchEmailsResponse());
        // Stored in UTC; 2026-11-29T05:00Z is still 28/11/2026 in Ensenada (UTC-8).
        ContratoActivado activado = new ContratoActivado(7, solicitud(), PlanAnuncio.MENSUAL,
                Instant.parse("2026-11-29T05:00:00Z"), Instant.parse("2026-12-29T05:00:00Z"));

        service("re_test", "equipo@smartbussing.mx").onContratoActivado(activado);

        ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
        List<CreateEmailOptions> correos = enviados(options);
        assertEquals(1, correos.size());
        assertEquals("application_approved", correos.get(0).getTemplate().getId());
        assertEquals(List.of("tacos@mail.com"), correos.get(0).getTo());
        var variables = correos.get(0).getTemplate().getVariables();
        assertEquals("Tacos SA", variables.get("EMPRESA_NOMBRE"));
        assertEquals("Tacos Ruiz", variables.get("LUGAR_NOMBRE"));
        assertEquals("Restaurante", variables.get("LUGAR_TIPO"));
        assertEquals("MENSUAL", variables.get("PLAN"));
        assertEquals("28/11/2026", variables.get("FECHA_INICIO"));
        assertEquals("28/12/2026", variables.get("FECHA_FIN"));
        assertEquals("contrato-activo/7", options.getValue().getIdempotencyKey());
    }

    @Test
    void contratoActivadoFailureIsSwallowed() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenThrow(new ResendException(500, "down"));
        ContratoActivado activado = new ContratoActivado(7, solicitud(), PlanAnuncio.MENSUAL,
                Instant.parse("2026-11-29T05:00:00Z"), Instant.parse("2026-12-29T05:00:00Z"));

        assertDoesNotThrow(() -> service("re_test", "equipo@smartbussing.mx").onContratoActivado(activado));
    }

    @Test
    void montoFormatsCentavos() {
        assertEquals("$499.00 MXN", AnuncioEmailService.monto(49900));
        assertEquals("$10.05 MXN", AnuncioEmailService.monto(1005));
    }

    @Test
    void blankApiKeySkipsSending() {
        service("", "equipo@smartbussing.mx").onSolicitudRegistrada(solicitud());

        verifyNoInteractions(batch);
    }

    @Test
    void springConstructorWithBlankKeyDoesNotFailAndDisablesSending() {
        // Mirrors context startup in CI/tests where RESEND_API_KEY is not set.
        AnuncioEmailService sinKey = assertDoesNotThrow(() -> new AnuncioEmailService("", FROM, ""));

        assertDoesNotThrow(() -> sinKey.onSolicitudRegistrada(solicitud()));
    }

    @Test
    void resendFailureIsSwallowed() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenThrow(new ResendException(401, "invalid key"));

        assertDoesNotThrow(() -> service("re_test", "equipo@smartbussing.mx").onSolicitudRegistrada(solicitud()));
    }
}
