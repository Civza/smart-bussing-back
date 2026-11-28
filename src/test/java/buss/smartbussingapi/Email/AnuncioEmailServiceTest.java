package buss.smartbussingapi.Email;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;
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
    void sendsThreeTemplatesToTheRightRecipients() throws ResendException {
        when(batch.send(anyList(), any(RequestOptions.class))).thenReturn(new CreateBatchEmailsResponse());

        service("re_test", "equipo@smartbussing.mx").onSolicitudRegistrada(solicitud());

        ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
        List<CreateEmailOptions> correos = enviados(options);
        assertEquals(3, correos.size());
        assertEquals("user_confirm", correos.get(0).getTemplate().getId());
        assertEquals(List.of("tacos@mail.com"), correos.get(0).getTo());
        assertEquals("payment_requested", correos.get(1).getTemplate().getId());
        assertEquals(List.of("tacos@mail.com"), correos.get(1).getTo());
        assertEquals("sb_team", correos.get(2).getTemplate().getId());
        assertEquals(List.of("equipo@smartbussing.mx"), correos.get(2).getTo());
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

        assertEquals(2, enviados(ArgumentCaptor.forClass(RequestOptions.class)).size());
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
