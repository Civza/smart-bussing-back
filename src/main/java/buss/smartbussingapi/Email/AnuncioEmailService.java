package buss.smartbussingapi.Email;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;
import buss.smartbussingapi.Contrato.ContratoActivado;
import buss.smartbussingapi.Contrato.ContratoAprobado;
import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.core.net.RequestOptions;
import com.resend.services.batch.model.CreateBatchEmailsResponse;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.Template;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AnuncioEmailService {

    private static final Logger log = LoggerFactory.getLogger(AnuncioEmailService.class);

    // Deadline shown to the company in local time (Ensenada), not UTC.
    private static final DateTimeFormatter FORMATO_EXPIRA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Tijuana"));
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
            .withZone(ZoneId.of("America/Tijuana"));

    // null when no API key is configured: sending is disabled (local runs, tests, CI).
    private final Resend resend;
    private final String from;
    private final String teamEmail;

    // The SDK throws on a blank key, so the client is only built when a key exists.
    // Bounded timeouts: sending runs in the request thread after commit.
    @Autowired
    public AnuncioEmailService(@Value("${resend.api-key:}") String apiKey,
                               @Value("${resend.from:Smart Bussing <onboarding@resend.dev>}") String from,
                               @Value("${resend.team-email:}") String teamEmail) {
        this(apiKey == null || apiKey.isBlank() ? null : Resend.builder()
                        .apiKey(apiKey)
                        .connectTimeout(Duration.ofSeconds(2))
                        .readTimeout(Duration.ofSeconds(5))
                        .build(),
                from, teamEmail);
    }

    AnuncioEmailService(Resend resend, String from, String teamEmail) {
        this.resend = resend;
        this.from = from;
        this.teamEmail = teamEmail;
    }

    // AFTER_COMMIT: a rolled-back request never sends mail. Failures are logged, never rethrown,
    // because the solicitud is already stored and the client must still get its 201.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSolicitudRegistrada(SolicitudAnuncioRegistrada solicitud) {
        if (resend == null) {
            log.warn("RESEND_API_KEY no configurada; correos de la solicitud {} omitidos", solicitud.lugarId());
            return;
        }

        Map<String, Object> variables = variables(solicitud);
        List<CreateEmailOptions> correos = new ArrayList<>();
        correos.add(correo(EmailTemplate.USER_CONFIRM, solicitud.empresaEmail(), variables));
        if (teamEmail != null && !teamEmail.isBlank()) {
            correos.add(correo(EmailTemplate.SB_TEAM, teamEmail, variables));
        } else {
            log.warn("RESEND_TEAM_EMAIL no configurado; correo sb_team de la solicitud {} omitido", solicitud.lugarId());
        }

        enviar(correos, "solicitud-anuncio/" + solicitud.lugarId(), solicitud.lugarId());
    }

    // Sent only after the approval commits, so a failed approval never emails a payment link.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onContratoAprobado(ContratoAprobado aprobado) {
        int lugarId = aprobado.datos().lugarId();
        if (resend == null) {
            log.warn("RESEND_API_KEY no configurada; correo payment_requested del contrato {} omitido", aprobado.idContrato());
            return;
        }
        Map<String, Object> variables = variables(aprobado.datos());
        variables.put("CHECKOUT_URL", aprobado.checkoutUrl());
        variables.put("PLAN", aprobado.plan().name());
        variables.put("MONTO", monto(aprobado.montoCentavos()));
        variables.put("LINK_EXPIRA", FORMATO_EXPIRA.format(aprobado.linkExpira()));
        enviar(List.of(correo(EmailTemplate.PAYMENT_REQUESTED, aprobado.datos().empresaEmail(), variables)),
                "contrato-pago/" + aprobado.idContrato(), lugarId);
    }

    // After the webhook's activation commits. A failure is only logged: the webhook already answered
    // and the contract is active, so a Stripe retry would not (and must not) resend it.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onContratoActivado(ContratoActivado activado) {
        if (resend == null) {
            log.warn("RESEND_API_KEY no configurada; correo application_approved del contrato {} omitido", activado.idContrato());
            return;
        }
        Map<String, Object> variables = variables(activado.datos());
        variables.put("PLAN", activado.plan().name());
        variables.put("FECHA_INICIO", FORMATO_FECHA.format(activado.fechaInicio()));
        variables.put("FECHA_FIN", FORMATO_FECHA.format(activado.fechaFin()));
        enviar(List.of(correo(EmailTemplate.APPLICATION_APPROVED, activado.datos().empresaEmail(), variables)),
                "contrato-activo/" + activado.idContrato(), activado.datos().lugarId());
    }

    // The idempotency key makes Resend drop a duplicate of the same batch (24 h window).
    private void enviar(List<CreateEmailOptions> correos, String idempotencyKey, int lugarId) {
        RequestOptions options = RequestOptions.builder()
                .setIdempotencyKey(idempotencyKey)
                .build();
        try {
            CreateBatchEmailsResponse response = resend.batch().send(correos, options);
            if (response != null && response.hasErrors()) {
                logFallo(lugarId, response.getErrorCount() + " correo(s) rechazados: " + response.getErrors());
            }
        } catch (ResendException | RuntimeException e) {
            logFallo(lugarId, e.getMessage());
        }
    }

    // 129900 -> "$1,299.00 MXN"
    static String monto(long centavos) {
        NumberFormat formato = NumberFormat.getNumberInstance(Locale.US);
        formato.setMinimumFractionDigits(2);
        formato.setMaximumFractionDigits(2);
        return "$" + formato.format(BigDecimal.valueOf(centavos, 2)) + " MXN";
    }

    private CreateEmailOptions correo(EmailTemplate template, String to, Map<String, Object> variables) {
        return CreateEmailOptions.builder()
                .from(from)
                .to(to)
                .template(Template.builder().id(template.alias()).variables(variables).build())
                .build();
    }

    // Nulls become "" so a template variable without fallback never blocks the send.
    private static Map<String, Object> variables(SolicitudAnuncioRegistrada s) {
        Map<String, Object> vars = new HashMap<>();
        vars.put("SOLICITUD_ID", String.valueOf(s.lugarId()));
        vars.put("EMPRESA_NOMBRE", valor(s.empresaNombre()));
        vars.put("EMPRESA_EMAIL", valor(s.empresaEmail()));
        vars.put("CONTACTO_NOMBRE", valor(s.contactoNombre()));
        vars.put("EMPRESA_TELEFONO", valor(s.empresaTelefono()));
        vars.put("LUGAR_NOMBRE", valor(s.lugarNombre()));
        vars.put("LUGAR_TIPO", valor(s.lugarTipo()));
        vars.put("LUGAR_DIRECCION", valor(s.lugarDireccion()));
        return vars;
    }

    private static String valor(String v) {
        return v == null ? "" : v;
    }

    // Restores the previous event_type: SecurityAuditFilter shares this MDC for the same request.
    private static void logFallo(int lugarId, String detalle) {
        String eventTypePrevio = MDC.get("event_type");
        try {
            MDC.put("event_type", "email_send_failed");
            MDC.put("lugar_id", String.valueOf(lugarId));
            log.error("Fallo al enviar correos de la solicitud de anuncio {}: {}", lugarId, detalle);
        } finally {
            if (eventTypePrevio == null) {
                MDC.remove("event_type");
            } else {
                MDC.put("event_type", eventTypePrevio);
            }
            MDC.remove("lugar_id");
        }
    }
}
