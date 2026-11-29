package buss.smartbussingapi.Stripe;

import buss.smartbussingapi.commons.exceptions.InvalidDataException;
import buss.smartbussingapi.commons.exceptions.PaymentProviderException;
import buss.smartbussingapi.commons.exceptions.PaymentsUnavailableException;
import com.stripe.StripeClient;
import com.stripe.exception.ApiException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StripeCheckoutServiceTest {

    private static final String WHSEC = "whsec_test_secret";
    private static final Instant AHORA = Instant.parse("2026-11-28T20:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AHORA, ZoneOffset.UTC);

    private static StripeCheckoutService servicio(StripeClient client, double horas) {
        return new StripeCheckoutService(client, WHSEC, "https://sb.mx/ok?session_id={CHECKOUT_SESSION_ID}",
                "https://sb.mx/cancel", horas, CLOCK);
    }

    private static StripeClient clientDevolviendo(Session session) throws Exception {
        StripeClient client = mock(StripeClient.class, RETURNS_DEEP_STUBS);
        when(client.v1().checkout().sessions().create(any(SessionCreateParams.class), any(RequestOptions.class)))
                .thenReturn(session);
        return client;
    }

    private static Session session() {
        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_test_1");
        when(session.getUrl()).thenReturn("https://checkout.stripe.com/c/pay/cs_test_1");
        return session;
    }

    @Test
    void crearCheckout_SendsOneTimeCardPaymentWithServerSidePrice() throws Exception {
        StripeClient client = clientDevolviendo(session());

        StripeCheckoutService.CheckoutCreado creado =
                servicio(client, 2).crearCheckout(7, "Anuncio TRIMESTRAL - Tacos Ruiz", 129900, "tacos@mail.com");

        ArgumentCaptor<SessionCreateParams> params = ArgumentCaptor.forClass(SessionCreateParams.class);
        ArgumentCaptor<RequestOptions> options = ArgumentCaptor.forClass(RequestOptions.class);
        verify(client.v1().checkout().sessions()).create(params.capture(), options.capture());
        SessionCreateParams p = params.getValue();
        assertEquals(SessionCreateParams.Mode.PAYMENT, p.getMode());
        assertEquals(List.of(SessionCreateParams.AllowedPaymentMethodType.CARD), p.getAllowedPaymentMethodTypes());
        SessionCreateParams.LineItem.PriceData precio = p.getLineItems().get(0).getPriceData();
        assertEquals("mxn", precio.getCurrency());
        assertEquals(129900L, precio.getUnitAmount());
        assertEquals("Anuncio TRIMESTRAL - Tacos Ruiz", precio.getProductData().getName());
        assertEquals("7", p.getMetadata().get("contrato_id"));
        assertEquals("7", p.getClientReferenceId());
        assertEquals("tacos@mail.com", p.getCustomerEmail());
        assertEquals(AHORA.plusSeconds(2 * 3600).getEpochSecond(), p.getExpiresAt());
        // Key varies with expires_at so a retry after a failed approval isn't rejected by Stripe.
        assertEquals("contrato-checkout/7/" + AHORA.plusSeconds(2 * 3600).getEpochSecond(),
                options.getValue().getIdempotencyKey());
        assertEquals("cs_test_1", creado.sessionId());
        assertEquals("https://checkout.stripe.com/c/pay/cs_test_1", creado.url());
    }

    @Test
    void expiryIsClampedInsideStripeLimits() throws Exception {
        StripeClient client = clientDevolviendo(session());
        servicio(client, 24).crearCheckout(1, "x", 49900, "a@b.mx");
        servicio(client, 0.1).crearCheckout(2, "x", 49900, "a@b.mx");

        ArgumentCaptor<SessionCreateParams> params = ArgumentCaptor.forClass(SessionCreateParams.class);
        verify(client.v1().checkout().sessions(), times(2)).create(params.capture(), any(RequestOptions.class));
        assertEquals(AHORA.plusSeconds(StripeCheckoutService.MAX_EXPIRA_SEGUNDOS).getEpochSecond(),
                params.getAllValues().get(0).getExpiresAt());
        assertEquals(AHORA.plusSeconds(StripeCheckoutService.MIN_EXPIRA_SEGUNDOS).getEpochSecond(),
                params.getAllValues().get(1).getExpiresAt());
    }

    @Test
    void stripeErrorBecomesProviderException() throws Exception {
        StripeClient client = mock(StripeClient.class, RETURNS_DEEP_STUBS);
        when(client.v1().checkout().sessions().create(any(SessionCreateParams.class), any(RequestOptions.class)))
                .thenThrow(new ApiException("boom", "req_1", null, 500, null));

        assertThrows(PaymentProviderException.class,
                () -> servicio(client, 24).crearCheckout(7, "x", 49900, "a@b.mx"));
    }

    @Test
    void withoutSecretKeyPaymentsAreUnavailable() {
        StripeCheckoutService deshabilitado = new StripeCheckoutService("", "", "", "", 24);

        assertThrows(PaymentsUnavailableException.class, () -> deshabilitado.crearCheckout(7, "x", 49900, "a@b.mx"));
        assertThrows(PaymentsUnavailableException.class, () -> deshabilitado.verificarEvento("{}", "t=1,v1=x"));
    }

    @Test
    void secretKeyWithoutRedirectUrlsFailsAtStartup() {
        assertThrows(IllegalStateException.class,
                () -> new StripeCheckoutService(mock(StripeClient.class), WHSEC, "", "https://sb.mx/cancel", 24, CLOCK));
    }

    // Real HMAC-SHA256 signature in Stripe's format: t=<ts>,v1=hex(HMAC(secret, "<ts>.<payload>")).
    private static String firma(String payload, String secreto) throws Exception {
        long t = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hmac = mac.doFinal((t + "." + payload).getBytes(StandardCharsets.UTF_8));
        return "t=" + t + ",v1=" + HexFormat.of().formatHex(hmac);
    }

    private static final String PAYLOAD = "{\"id\":\"evt_1\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
            + "\"data\":{\"object\":{\"id\":\"cs_test_1\",\"object\":\"checkout.session\"}}}";

    @Test
    void verificarEvento_AcceptsValidSignature() throws Exception {
        StripeCheckoutService service = servicio(new StripeClient("sk_test_fake"), 24);

        Event event = service.verificarEvento(PAYLOAD, firma(PAYLOAD, WHSEC));

        assertEquals("evt_1", event.getId());
        assertEquals("checkout.session.completed", event.getType());
    }

    @Test
    void verificarEvento_RejectsWrongSecretTamperedBodyOrMissingHeader() throws Exception {
        StripeCheckoutService service = servicio(new StripeClient("sk_test_fake"), 24);

        assertThrows(InvalidDataException.class, () -> service.verificarEvento(PAYLOAD, firma(PAYLOAD, "whsec_otro")));
        assertThrows(InvalidDataException.class,
                () -> service.verificarEvento(PAYLOAD.replace("evt_1", "evt_2"), firma(PAYLOAD, WHSEC)));
        assertThrows(InvalidDataException.class, () -> service.verificarEvento(PAYLOAD, null));
    }
}
