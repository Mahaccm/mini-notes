package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;

class GcpLogFormatterTest {

    @Test
    void producesOneJsonLinePerEventWithCloudLoggingFields() {
        LoggerContext ctx = new LoggerContext();
        Logger logger = ctx.getLogger("com.ccm.notes.Demo");
        LoggingEvent event = new LoggingEvent("x", logger, Level.WARN, "hello \"quoted\"", null, null);
        event.setMDCPropertyMap(Map.of("requestId", "abc-12345678"));

        String line = new GcpLogFormatter().format(event);

        assertThat(line).endsWith("}\n").doesNotContain("\n{");
        assertThat(line).contains("\"severity\":\"WARNING\"").contains("\"message\":\"hello \\\"quoted\\\"\"")
                .contains("\"requestId\":\"abc-12345678\"").contains("\"timestamp\":\"");
    }

    @Test
    void errorWithExceptionKeepsStackTraceInsideTheMessageField() {
        LoggerContext ctx = new LoggerContext();
        Logger logger = ctx.getLogger("demo");
        LoggingEvent event = new LoggingEvent("x", logger, Level.ERROR, "boom", new IllegalStateException("bad"), null);
        event.setMDCPropertyMap(Map.of());
        String line = new GcpLogFormatter().format(event);
        assertThat(line).contains("\"severity\":\"ERROR\"").contains("IllegalStateException");
        assertThat(line.lines().count()).isEqualTo(1); // newlines are escaped inside the JSON string
    }
}
