package com.ccm.notes;

import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLogFormatter;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;

// One JSON object per log line on stdout, using the field names Cloud Logging understands
// (severity, message, timestamp). Spring Boot 4.2 has no built-in "gcp" format, so we provide one.
// Enabled by the cloud profile: logging.structured.format.console=com.ccm.notes.GcpLogFormatter
// Stack traces go inside "message" so one error stays one log entry. Request bodies are never logged.
public class GcpLogFormatter implements StructuredLogFormatter<ILoggingEvent> {

    private final JsonWriter<ILoggingEvent> writer = JsonWriter.<ILoggingEvent>of(members -> {
        members.add("severity", GcpLogFormatter::severity);
        members.add("timestamp", event -> event.getInstant().toString());
        members.add("message", GcpLogFormatter::message);
        members.add("logger", ILoggingEvent::getLoggerName);
        members.add("thread", ILoggingEvent::getThreadName);
        members.add("requestId", event -> event.getMDCPropertyMap().get("requestId")).whenNotNull();
    }).withNewLineAtEnd();

    @Override
    public String format(ILoggingEvent event) {
        return writer.writeToString(event);
    }

    private static String message(ILoggingEvent event) {
        String message = event.getFormattedMessage();
        if (event.getThrowableProxy() != null) {
            message += "\n" + ThrowableProxyUtil.asString(event.getThrowableProxy());
        }
        return message;
    }

    private static String severity(ILoggingEvent event) {
        Level level = event.getLevel();
        return switch (level.toInt()) {
            case Level.ERROR_INT -> "ERROR";
            case Level.WARN_INT -> "WARNING";
            case Level.INFO_INT -> "INFO";
            default -> "DEBUG";
        };
    }
}
