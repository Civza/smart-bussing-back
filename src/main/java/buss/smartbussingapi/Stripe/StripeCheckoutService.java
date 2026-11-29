package buss.smartbussingapi.Stripe;

import buss.smartbussingapi.commons.exceptions.InvalidDataException;
import buss.smartbussingapi.commons.exceptions.PaymentProviderException;
import buss.smartbussingapi.commons.exceptions.PaymentsUnavailableException;
import com.stripe.StripeClient;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

// Single entry point to Stripe. All configuration comes strictly from env vars; with no secret key
// payments are disabled (503) so local runs and CI start without Stripe credentials.
@Service
public final class StripeCheckoutService {

    private static final Logger log = LoggerFactory.getLogger(StripeCheckoutService.class);

    // Stripe accepts expires_at between 30 min and 24 h after creation; keep a margin for clock skew.
    static final long MIN_EXPIRA_SEGUNDOS = 31 * 60;
    static final long MAX_EXPIRA_SEGUNDOS = 24 * 3600 - 5 * 60;

    private final StripeClient client;
    private final String webhookSecret;
    private final String successUrl;
    private final String cancelUrl;
    private final long expiraSegundos;
    private final Clock clock;

    @Autowired
    public StripeCheckoutService(@Value("${stripe.secret-key:}") String secretKey,
                                 @Value("${stripe.webhook-secret:}") String webhookSecret,
                                 @Value("${stripe.success-url:}") String successUrl,
                                 @Value("${stripe.cancel-url:}") String cancelUrl,
                                 @Value("${stripe.checkout-expira-horas:24}") double expiraHoras) {
        this(isBlank(secretKey) ? null : StripeClient.builder()
                        .setApiKey(secretKey)
                        .setConnectTimeout(5_000)
                        .setReadTimeout(20_000)
                        // The SDK reuses the same idempotency key on its own retries.
                        .setMaxNetworkRetries(2)
                        .build(),
                webhookSecret, successUrl, cancelUrl, expiraHoras, Clock.systemUTC());
    }

    StripeCheckoutService(StripeClient client, String webhookSecret, String successUrl, String cancelUrl,
                          double expiraHoras, Clock clock) {
        // Half-configured payments are a deploy error: fail at startup, not on the first approval.
        if (client != null && (isBlank(successUrl) || isBlank(cancelUrl))) {
            throw new IllegalStateException("STRIPE_SUCCESS_URL y STRIPE_CANCEL_URL son obligatorias con STRIPE_SECRET_KEY");
        }
        long segundos = Math.round(expiraHoras * 3600);
        this.client = client;
        this.webhookSecret = webhookSecret;
        this.successUrl = successUrl;
        this.cancelUrl = cancelUrl;
        this.expiraSegundos = Math.max(MIN_EXPIRA_SEGUNDOS, Math.min(MAX_EXPIRA_SEGUNDOS, segundos));
        this.clock = clock;
    }

    public record CheckoutCreado(String sessionId, String url, Instant expiraEn) { }

    public CheckoutCreado crearCheckout(int idContrato, String producto, long montoCentavos, String emailCliente) {
        if (client == null) {
            throw new PaymentsUnavailableException("Los pagos no estan configurados (STRIPE_SECRET_KEY)");
        }
        Instant expira = clock.instant().plusSeconds(expiraSegundos);
        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .addAllowedPaymentMethodType(SessionCreateParams.AllowedPaymentMethodType.CARD)
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl)
                .setCustomerEmail(emailCliente)
                .setClientReferenceId(String.valueOf(idContrato))
                .putMetadata("contrato_id", String.valueOf(idContrato))
                .setExpiresAt(expira.getEpochSecond())
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("mxn")
                                .setUnitAmount(montoCentavos)
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName(producto)
                                        .build())
                                .build())
                        .build())
                .build();
        // The key includes expires_at, which changes on every approval attempt. The SDK's network
        // retries within this call reuse the same params, so they still dedupe. A new attempt after a
        // rolled-back one gets a fresh session instead of a 24 h "same key, different params" lockout;
        // the orphan session was never returned or emailed and expires unused.
        RequestOptions options = RequestOptions.builder()
                .setIdempotencyKey("contrato-checkout/" + idContrato + "/" + expira.getEpochSecond())
                .build();
        try {
            Session session = client.v1().checkout().sessions().create(params, options);
            Instant expiraReal = session.getExpiresAt() != null ? Instant.ofEpochSecond(session.getExpiresAt()) : expira;
            return new CheckoutCreado(session.getId(), session.getUrl(), expiraReal);
        } catch (StripeException e) {
            logStripeError(idContrato, e);
            throw new PaymentProviderException("No se pudo crear la sesion de pago", e);
        }
    }

    // Raw body + Stripe-Signature header, verified with the endpoint's whsec_ (default 5 min tolerance).
    public Event verificarEvento(String payload, String firmaHeader) {
        if (client == null || isBlank(webhookSecret)) {
            throw new PaymentsUnavailableException("El webhook de Stripe no esta configurado (STRIPE_WEBHOOK_SECRET)");
        }
        if (isBlank(firmaHeader) || payload == null) {
            throw new InvalidDataException("Falta la firma Stripe-Signature");
        }
        try {
            return client.constructEvent(payload, firmaHeader, webhookSecret);
        } catch (SignatureVerificationException e) {
            log.warn("Firma de webhook de Stripe invalida");
            throw new InvalidDataException("Firma de webhook invalida");
        }
    }

    private static void logStripeError(int idContrato, StripeException e) {
        try {
            MDC.put("event_type", "stripe_error");
            MDC.put("contrato_id", String.valueOf(idContrato));
            log.error("Stripe rechazo la creacion del checkout del contrato {}: {} (request {})",
                    idContrato, e.getMessage(), e.getRequestId());
        } finally {
            MDC.remove("event_type");
            MDC.remove("contrato_id");
        }
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }
}
