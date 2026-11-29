package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.commons.exceptions.PaymentsUnavailableException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlanPreciosTest {

    @Test
    void readsPricesInCentavos() {
        PlanPrecios precios = new PlanPrecios("49900", " 129900 ", "449900");

        assertEquals(49900, precios.centavos(PlanAnuncio.MENSUAL));
        assertEquals(129900, precios.centavos(PlanAnuncio.TRIMESTRAL));
        assertEquals(449900, precios.centavos(PlanAnuncio.ANUAL));
    }

    @Test
    void unconfiguredPriceIsUnavailableOnUse() {
        PlanPrecios precios = new PlanPrecios("49900", "", null);

        assertThrows(PaymentsUnavailableException.class, () -> precios.centavos(PlanAnuncio.TRIMESTRAL));
        assertThrows(PaymentsUnavailableException.class, () -> precios.centavos(PlanAnuncio.ANUAL));
    }

    @Test
    void priceBelowStripeMinimumFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> new PlanPrecios("999", "129900", "449900"));
    }

    @Test
    void nonNumericPriceFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> new PlanPrecios("499.00", "129900", "449900"));
    }

    @Test
    void planDurations() {
        assertEquals(1, PlanAnuncio.MENSUAL.meses());
        assertEquals(3, PlanAnuncio.TRIMESTRAL.meses());
        assertEquals(12, PlanAnuncio.ANUAL.meses());
    }
}
