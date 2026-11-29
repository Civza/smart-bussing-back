package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.commons.exceptions.PaymentsUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

// Plan prices in centavos MXN, strictly from env so they change without a deploy.
@Component
public final class PlanPrecios {

    // Stripe's minimum charge for MXN is $10.00.
    static final long MINIMO_CENTAVOS = 1000;

    private final Map<PlanAnuncio, Long> precios = new EnumMap<>(PlanAnuncio.class);

    public PlanPrecios(@Value("${stripe.precio.mensual:}") String mensual,
                       @Value("${stripe.precio.trimestral:}") String trimestral,
                       @Value("${stripe.precio.anual:}") String anual) {
        registrar(PlanAnuncio.MENSUAL, mensual);
        registrar(PlanAnuncio.TRIMESTRAL, trimestral);
        registrar(PlanAnuncio.ANUAL, anual);
    }

    // A configured-but-invalid price is a deploy error: fail at startup, not at the first payment.
    private void registrar(PlanAnuncio plan, String valor) {
        if (valor == null || valor.isBlank()) {
            return;
        }
        long centavos;
        try {
            centavos = Long.parseLong(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("STRIPE_PRECIO_" + plan + " debe ser un entero en centavos MXN", e);
        }
        if (centavos < MINIMO_CENTAVOS) {
            throw new IllegalStateException("STRIPE_PRECIO_" + plan + " debe ser >= " + MINIMO_CENTAVOS + " centavos");
        }
        precios.put(plan, centavos);
    }

    public long centavos(PlanAnuncio plan) {
        Long centavos = precios.get(plan);
        if (centavos == null) {
            throw new PaymentsUnavailableException("El precio del plan " + plan + " no esta configurado");
        }
        return centavos;
    }
}
