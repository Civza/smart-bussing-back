package buss.smartbussingapi.Stripe;

import buss.smartbussingapi.Contrato.Contrato;
import buss.smartbussingapi.Contrato.ContratoActivado;
import buss.smartbussingapi.Contrato.ContratoRepository;
import buss.smartbussingapi.Contrato.PlanAnuncio;
import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Lugar.Lugar;
import com.stripe.Stripe;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StripeWebhookServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-28T20:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 11, 28, 20, 0);

    @Mock
    private ContratoRepository contratoRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private StripeWebhookService service() {
        return new StripeWebhookService(contratoRepository, eventPublisher, CLOCK);
    }

    // Same shape Stripe sends; api_version must match the SDK's or the data object can't be deserialized.
    private static Event evento(String tipo, String paymentStatus, String contratoIdMetadata, String apiVersion) {
        String json = """
                {"id":"evt_1","object":"event","api_version":"%s","type":"%s",
                 "data":{"object":{"id":"cs_test_1","object":"checkout.session","payment_status":"%s",
                 "payment_intent":"pi_1","metadata":{"contrato_id":"%s"}}}}
                """.formatted(apiVersion, tipo, paymentStatus, contratoIdMetadata);
        return Webhook.constructEventWithoutVerification(json);
    }

    private static Event evento(String tipo, String paymentStatus) {
        return evento(tipo, paymentStatus, "7", Stripe.API_VERSION);
    }

    private void contratoExistente() {
        Empresa empresa = new Empresa();
        empresa.setName("Tacos SA");
        empresa.setEmail("tacos@mail.com");
        Lugar lugar = new Lugar();
        lugar.setLugarId(15);
        lugar.setName("Tacos Ruiz");
        lugar.setTipo("Restaurante");
        lugar.setEmpresa(empresa);
        Contrato contrato = new Contrato();
        contrato.setIdContrato(7);
        contrato.setPlan(PlanAnuncio.TRIMESTRAL);
        contrato.setLugar(lugar);
        when(contratoRepository.findByStripeSessionId("cs_test_1")).thenReturn(Optional.of(contrato));
    }

    @Test
    void completedAndPaid_ActivatesForPlanMonths() {
        contratoExistente();
        when(contratoRepository.activar("cs_test_1", AHORA, AHORA.plusMonths(3), "pi_1")).thenReturn(1);

        service().procesar(evento(StripeWebhookService.COMPLETED, "paid"));

        verify(contratoRepository).activar("cs_test_1", AHORA, AHORA.plusMonths(3), "pi_1");
        ArgumentCaptor<ContratoActivado> evento = ArgumentCaptor.forClass(ContratoActivado.class);
        verify(eventPublisher).publishEvent(evento.capture());
        assertEquals(7, evento.getValue().idContrato());
        assertEquals("tacos@mail.com", evento.getValue().datos().empresaEmail());
        assertEquals(PlanAnuncio.TRIMESTRAL, evento.getValue().plan());
        assertEquals(Instant.parse("2026-11-28T20:00:00Z"), evento.getValue().fechaInicio());
        assertEquals(Instant.parse("2027-02-28T20:00:00Z"), evento.getValue().fechaFin());
    }

    @Test
    void duplicateCompletedEvent_IsANoOp() {
        contratoExistente();
        when(contratoRepository.activar(any(), any(), any(), any())).thenReturn(0);

        service().procesar(evento(StripeWebhookService.COMPLETED, "paid"));
        service().procesar(evento(StripeWebhookService.COMPLETED, "paid"));

        // The guarded UPDATE is what dedupes: calling it twice is safe, nothing else is written.
        verify(contratoRepository, times(2)).activar(any(), any(), any(), any());
        verify(contratoRepository, never()).save(any());
        // No activation happened, so no application_approved email either.
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void completedButUnpaid_DoesNotActivate() {
        service().procesar(evento(StripeWebhookService.COMPLETED, "unpaid"));

        verify(contratoRepository, never()).activar(any(), any(), any(), any());
    }

    @Test
    void unknownSession_IsIgnored() {
        when(contratoRepository.findByStripeSessionId("cs_test_1")).thenReturn(Optional.empty());

        service().procesar(evento(StripeWebhookService.COMPLETED, "paid"));

        verify(contratoRepository, never()).activar(any(), any(), any(), any());
    }

    @Test
    void metadataMismatch_IsIgnored() {
        contratoExistente();

        service().procesar(evento(StripeWebhookService.COMPLETED, "paid", "8", Stripe.API_VERSION));

        verify(contratoRepository, never()).activar(any(), any(), any(), any());
    }

    @Test
    void expired_CancelsPendingContract() {
        contratoExistente();
        when(contratoRepository.cancelarPorExpiracion("cs_test_1")).thenReturn(1);

        service().procesar(evento(StripeWebhookService.EXPIRED, "unpaid"));

        verify(contratoRepository).cancelarPorExpiracion("cs_test_1");
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void otherEventTypes_AreIgnored() {
        service().procesar(evento("payment_intent.created", "unpaid"));

        verifyNoInteractions(contratoRepository);
    }

    @Test
    void apiVersionMismatch_FailsSoStripeRetriesAndShowsTheError() {
        Event event = evento(StripeWebhookService.COMPLETED, "paid", "7", "2020-08-27");

        assertThrows(IllegalStateException.class, () -> service().procesar(event));
    }
}
