package buss.smartbussingapi.Email;

import buss.smartbussingapi.Anuncio.SolicitudAnuncioRegistrada;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class AnuncioEmailService {

    private static final Logger log = LoggerFactory.getLogger(AnuncioEmailService.class);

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
        correos.add(correo(EmailTemplate.PAYMENT_REQUESTED, solicitud.empresaEmail(), variables));
        if (teamEmail != null && !teamEmail.isBlank()) {
            correos.add(correo(EmailTemplate.SB_TEAM, teamEmail, variables));
        } else {
            log.warn("RESEND_TEAM_EMAIL no configurado; correo sb_team de la solicitud {} omitido", solicitud.lugarId());
        }

        // Same key on a retry of this solicitud makes Resend drop the duplicate batch (24 h window).
        RequestOptions options = RequestOptions.builder()
                .setIdempotencyKey("solicitud-anuncio/" + solicitud.lugarId())
                .build();
        try {
            CreateBatchEmailsResponse response = resend.batch().send(correos, options);
            if (response != null && response.hasErrors()) {
                logFallo(solicitud.lugarId(), response.getErrorCount() + " correo(s) rechazados: " + response.getErrors());
            }
        } catch (ResendException | RuntimeException e) {
            logFallo(solicitud.lugarId(), e.getMessage());
        }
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
