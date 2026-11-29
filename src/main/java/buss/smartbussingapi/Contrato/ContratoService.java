package buss.smartbussingapi.Contrato;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;
import buss.smartbussingapi.Empresa.Empresa;
import buss.smartbussingapi.Lugar.Lugar;
import buss.smartbussingapi.Stripe.StripeCheckoutService;
import buss.smartbussingapi.Stripe.StripeCheckoutService.CheckoutCreado;
import buss.smartbussingapi.commons.exceptions.InvalidDataException;
import buss.smartbussingapi.commons.exceptions.NotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContratoService {

    private final ContratoRepository contratoRepository;
    private final PlanPrecios planPrecios;
    private final StripeCheckoutService stripeCheckoutService;
    private final ApplicationEventPublisher eventPublisher;

    public ContratoService(ContratoRepository contratoRepository, PlanPrecios planPrecios,
                           StripeCheckoutService stripeCheckoutService, ApplicationEventPublisher eventPublisher) {
        this.contratoRepository = contratoRepository;
        this.planPrecios = planPrecios;
        this.stripeCheckoutService = stripeCheckoutService;
        this.eventPublisher = eventPublisher;
    }

    // Runs inside the solicitud transaction. The price is frozen here, when the company picks the plan.
    public Contrato crearPendiente(Lugar lugar, PlanAnuncio plan) {
        Contrato contrato = new Contrato();
        contrato.setLugar(lugar);
        contrato.setPlan(plan);
        contrato.setMonto(Math.toIntExact(planPrecios.centavos(plan)));
        contrato.setEstado(EstadoContrato.PENDIENTE_APROBACION);
        return contratoRepository.save(contrato);
    }

    @Transactional
    public AprobacionResponse aprobar(int idContrato) {
        Contrato contrato = contratoRepository.findById(idContrato)
                .orElseThrow(() -> new NotFoundException("Contrato " + idContrato + " no encontrado"));
        if (contrato.getEstado() != EstadoContrato.PENDIENTE_APROBACION) {
            throw new InvalidDataException("El contrato " + idContrato + " no esta pendiente de aprobacion (estado "
                    + contrato.getEstado() + ")");
        }

        Lugar lugar = contrato.getLugar();
        Empresa empresa = lugar.getEmpresa();
        CheckoutCreado checkout = stripeCheckoutService.crearCheckout(idContrato,
                "Anuncio " + contrato.getPlan() + " - " + lugar.getName(), contrato.getMonto(), empresa.getEmail());

        // Guarded UPDATE: a concurrent approval of the same contract loses here instead of overwriting.
        if (contratoRepository.marcarPendientePago(idContrato, checkout.sessionId()) == 0) {
            throw new InvalidDataException("El contrato " + idContrato + " ya fue aprobado");
        }

        eventPublisher.publishEvent(new ContratoAprobado(idContrato, SolicitudAnuncioRegistrada.de(lugar),
                contrato.getPlan(), contrato.getMonto(), checkout.url(), checkout.expiraEn()));
        return new AprobacionResponse(idContrato, checkout.url(), checkout.expiraEn());
    }
}
