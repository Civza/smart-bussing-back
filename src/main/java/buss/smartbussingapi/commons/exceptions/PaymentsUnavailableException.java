package buss.smartbussingapi.commons.exceptions;

// Payments are not configured (missing Stripe env vars): 503 instead of a generic 500.
public class PaymentsUnavailableException extends RuntimeException {
    public PaymentsUnavailableException(String message) {
        super(message);
    }
}
