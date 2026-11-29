package buss.smartbussingapi.Stripe;

import com.stripe.model.Event;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Public but signed. Status codes drive Stripe's retries: 2xx = done, 400 = bad signature (no point
// retrying), 5xx = our failure, so Stripe retries for up to 3 days.
@RestController
@RequestMapping("api/v1/stripe")
public class StripeWebhookController {

    private final StripeCheckoutService stripeCheckoutService;
    private final StripeWebhookService stripeWebhookService;

    public StripeWebhookController(StripeCheckoutService stripeCheckoutService, StripeWebhookService stripeWebhookService) {
        this.stripeCheckoutService = stripeCheckoutService;
        this.stripeWebhookService = stripeWebhookService;
    }

    // String body = the raw payload; parsing it to an object first would break the signature check.
    @PostMapping("/webhook")
    @ResponseStatus(HttpStatus.OK)
    public void recibir(@RequestBody(required = false) String payload,
                        @RequestHeader(value = "Stripe-Signature", required = false) String firma) {
        Event event = stripeCheckoutService.verificarEvento(payload, firma);
        stripeWebhookService.procesar(event);
    }
}
