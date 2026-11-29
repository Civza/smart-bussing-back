package buss.smartbussingapi.commons.exceptions;

// Stripe rejected or failed a call: 502, the upstream provider is at fault, not the client.
public class PaymentProviderException extends RuntimeException {
    public PaymentProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
