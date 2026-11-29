package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Lugar.Lugar;
import buss.smartbussingapi.Stripe.StripeCheckoutService;
import buss.smartbussingapi.Stripe.StripeCheckoutService.CheckoutCreado;
import buss.smartbussingapi.commons.exceptions.InvalidDataException;
import buss.smartbussingapi.commons.exceptions.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ContratoServiceTest {

    private static final Instant EXPIRA = Instant.parse("2026-11-29T22:30:00Z");

    @Mock
    private ContratoRepository contratoRepository;

    @Mock
    private PlanPrecios planPrecios;

    @Mock
    private StripeCheckoutService stripeCheckoutService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private ContratoService service;

    private static Contrato contrato(EstadoContrato estado) {
        Empresa empresa = new Empresa();
        empresa.setName("Tacos SA");
        empresa.setEmail("tacos@mail.com");
        Lugar lugar = new Lugar();
        lugar.setLugarId(15);
        lugar.setName("Tacos Ruiz");
        lugar.setEmpresa(empresa);
        Contrato contrato = new Contrato();
        contrato.setIdContrato(7);
        contrato.setPlan(PlanAnuncio.TRIMESTRAL);
        contrato.setMonto(129900);
        contrato.setEstado(estado);
        contrato.setLugar(lugar);
        return contrato;
    }

    @Test
    void crearPendiente_FreezesConfiguredPrice() {
        when(planPrecios.centavos(PlanAnuncio.ANUAL)).thenReturn(449900L);
        when(contratoRepository.save(any(Contrato.class))).thenAnswer(inv -> inv.getArgument(0));
        Lugar lugar = new Lugar();

        Contrato creado = service.crearPendiente(lugar, PlanAnuncio.ANUAL);

        assertEquals(449900, creado.getMonto());
        assertEquals(EstadoContrato.PENDIENTE_APROBACION, creado.getEstado());
        assertSame(lugar, creado.getLugar());
        assertNull(creado.getFechaInicio());
    }

    @Test
    void aprobar_CreatesCheckoutMarksPendingPaymentAndPublishesEvent() {
        when(contratoRepository.findById(7)).thenReturn(Optional.of(contrato(EstadoContrato.PENDIENTE_APROBACION)));
        when(stripeCheckoutService.crearCheckout(7, "Anuncio TRIMESTRAL - Tacos Ruiz", 129900, "tacos@mail.com"))
                .thenReturn(new CheckoutCreado("cs_test_1", "https://checkout.stripe.com/c/pay/cs_test_1", EXPIRA));
        when(contratoRepository.marcarPendientePago(7, "cs_test_1")).thenReturn(1);

        AprobacionResponse response = service.aprobar(7);

        assertEquals("https://checkout.stripe.com/c/pay/cs_test_1", response.checkoutUrl());
        assertEquals(EXPIRA, response.linkExpira());
        ArgumentCaptor<ContratoAprobado> evento = ArgumentCaptor.forClass(ContratoAprobado.class);
        verify(eventPublisher).publishEvent(evento.capture());
        assertEquals(7, evento.getValue().idContrato());
        assertEquals("tacos@mail.com", evento.getValue().datos().empresaEmail());
        assertEquals(129900, evento.getValue().montoCentavos());
        assertEquals("https://checkout.stripe.com/c/pay/cs_test_1", evento.getValue().checkoutUrl());
    }

    @Test
    void aprobar_NotFound() {
        when(contratoRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> service.aprobar(99));
        verifyNoInteractions(stripeCheckoutService, eventPublisher);
    }

    @Test
    void aprobar_WrongState_DoesNotCallStripe() {
        when(contratoRepository.findById(7)).thenReturn(Optional.of(contrato(EstadoContrato.PENDIENTE_PAGO)));

        assertThrows(InvalidDataException.class, () -> service.aprobar(7));
        verifyNoInteractions(stripeCheckoutService, eventPublisher);
    }

    @Test
    void aprobar_LosesConcurrentRace_NoEmailEvent() {
        when(contratoRepository.findById(7)).thenReturn(Optional.of(contrato(EstadoContrato.PENDIENTE_APROBACION)));
        when(stripeCheckoutService.crearCheckout(anyInt(), any(), anyLong(), any()))
                .thenReturn(new CheckoutCreado("cs_test_1", "https://checkout.stripe.com/c/pay/cs_test_1", EXPIRA));
        when(contratoRepository.marcarPendientePago(7, "cs_test_1")).thenReturn(0);

        assertThrows(InvalidDataException.class, () -> service.aprobar(7));
        verifyNoInteractions(eventPublisher);
    }
}
