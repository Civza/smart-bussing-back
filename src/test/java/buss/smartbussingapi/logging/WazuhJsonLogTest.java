package buss.smartbussingapi.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.OutputStreamAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Wazuh rules match on MDC fields (event_type, threat_type, client_ip...), so the JSON file
 * appender configured in logback-spring.xml must write them.
 */
@ActiveProfiles("test")
@SpringBootTest
class WazuhJsonLogTest {

    @Test
    void jsonFileAppenderWritesMdcFields() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Appender<ILoggingEvent> appender = context.getLogger(Logger.ROOT_LOGGER_NAME).getAppender("WAZUH_JSON_FILE");
        OutputStreamAppender<ILoggingEvent> fileAppender = assertInstanceOf(OutputStreamAppender.class, appender);

        LoggingEvent event = new LoggingEvent();
        event.setLoggerName("buss.smartbussingapi.Reporte.DlpValidationService");
        event.setLevel(Level.ERROR);
        event.setThreadName("test");
        event.setMessage("Alerta de seguridad");
        event.setTimeStamp(System.currentTimeMillis());
        event.setMDCPropertyMap(Map.of(
                "event_type", "security_alert",
                "threat_type", "OBSCENE_CONTENT",
                "client_ip", "10.0.0.1"));

        String json = new String(fileAppender.getEncoder().encode(event), StandardCharsets.UTF_8);

        assertTrue(json.contains("\"event_type\":\"security_alert\""), json);
        assertTrue(json.contains("\"threat_type\":\"OBSCENE_CONTENT\""), json);
        assertTrue(json.contains("\"client_ip\":\"10.0.0.1\""), json);
    }
}
