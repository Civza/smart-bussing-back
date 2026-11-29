package buss.smartbussingapi.Stripe;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;
import buss.smartbussingapi.Contrato.Contrato;
import buss.smartbussingapi.Contrato.ContratoActivado;
import buss.smartbussingapi.Contrato.ContratoRepository;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

// Fulfillment. Only a signed webhook may activate a contract; the success-page redirect proves nothing.
// Stripe retries, duplicates and reorders events, so every branch is idempotent (guarded UPDATEs).
@Service
public class StripeWebhookService {

    private static final Logger log = LoggerFactory.getLogger(StripeWebhookService.class);

    static final String COMPLETED = "checkout.session.completed";
    static final String EXPIRED = "checkout.session.expired";

    private final ContratoRepository contratoRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Autowired
    public StripeWebhookService(ContratoRepository contratoRepository, ApplicationEventPublisher eventPublisher) {
        this(contratoRepository, eventPublisher, Clock.systemUTC());
    }

    StripeWebhookService(ContratoRepository contratoRepository, ApplicationEventPublisher eventPublisher, Clock clock) {
        this.contratoRepository = contratoRepository;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public void procesar(Event event) {
        switch (event.getType()) {
            case COMPLETED -> activar(session(event), event.getId());
            case EXPIRED -> cancelar(session(event), event.getId());
            default -> log.debug("Evento de Stripe ignorado: {}", event.getType());
        }
    }

    private void activar(Session session, String eventId) {
        if (!"paid".equals(session.getPaymentStatus())) {
            // Card-only checkout is paid at completion; anything else is unexpected and not fulfilled.
            log.warn("Sesion {} completada sin pago (payment_status={}), evento {}",
                    session.getId(), session.getPaymentStatus(), eventId);
            return;
        }
        Optional<Contrato> contrato = contratoDe(session, eventId);
        if (contrato.isEmpty()) {
            return;
        }
        LocalDateTime inicio = LocalDateTime.now(clock);
        LocalDateTime fin = inicio.plusMonths(contrato.get().getPlan().meses());
        int filas = contratoRepository.activar(session.getId(), inicio, fin, session.getPaymentIntent());
        if (filas == 0) {
            log.info("Evento {} duplicado o tardio: el contrato {} ya no estaba PENDIENTE_PAGO",
                    eventId, contrato.get().getIdContrato());
        } else {
            log.info("Contrato {} ACTIVO hasta {} (evento {})", contrato.get().getIdContrato(), fin, eventId);
            // Only on the row that actually changed: a duplicate event never sends a second email.
            Contrato activo = contrato.get();
            eventPublisher.publishEvent(new ContratoActivado(activo.getIdContrato(),
                    SolicitudAnuncioRegistrada.de(activo.getLugar()), activo.getPlan(),
                    inicio.toInstant(ZoneOffset.UTC), fin.toInstant(ZoneOffset.UTC)));
        }
    }

    private void cancelar(Session session, String eventId) {
        if (contratoDe(session, eventId).isEmpty()) {
            return;
        }
        if (contratoRepository.cancelarPorExpiracion(session.getId()) == 0) {
            log.info("Evento {}: sesion {} expirada pero el contrato ya no estaba PENDIENTE_PAGO", eventId, session.getId());
        } else {
            log.info("Sesion {} expirada: contrato CANCELADO (evento {})", session.getId(), eventId);
        }
    }

    // A session we didn't create (e.g. `stripe trigger`, another integration) is acknowledged and ignored.
    // The metadata cross-check guards against a session id that somehow points at the wrong contract.
    private Optional<Contrato> contratoDe(Session session, String eventId) {
        Optional<Contrato> contrato = contratoRepository.findByStripeSessionId(session.getId());
        if (contrato.isEmpty()) {
            log.warn("Evento {} para sesion desconocida {}; ignorado", eventId, session.getId());
            return Optional.empty();
        }
        String metadataId = session.getMetadata() == null ? null : session.getMetadata().get("contrato_id");
        if (!String.valueOf(contrato.get().getIdContrato()).equals(metadataId)) {
            log.error("Evento {}: metadata contrato_id={} no coincide con el contrato {} de la sesion {}",
                    eventId, metadataId, contrato.get().getIdContrato(), session.getId());
            return Optional.empty();
        }
        return contrato;
    }

    // Empty when the event's API version doesn't match the SDK's pinned one (Stripe.API_VERSION).
    // Thrown so the webhook answers 500 and the failure is visible in the Stripe Dashboard.
    private static Session session(Event event) {
        StripeObject objeto = event.getDataObjectDeserializer().getObject()
                .orElseThrow(() -> new IllegalStateException("No se pudo deserializar el evento " + event.getId()
                        + "; revisar que la API version del endpoint coincida con la del SDK"));
        return (Session) objeto;
    }
}
