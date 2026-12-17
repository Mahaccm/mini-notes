package com.ccm.notes.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/** CLINIC_LIMIT_MB check: one WARNING when over, never fails the upload. Fake storage, no database. */
class ReportLimitWarningTest {

    private static final long MB = 1024 * 1024;
    private final ReportRepository repo = mock(ReportRepository.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger serviceLogger = (Logger) LoggerFactory.getLogger(ReportService.class);

    @BeforeEach
    void captureLogs() {
        logs.start();
        serviceLogger.addAppender(logs);
        when(repo.save(any(Report.class))).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void stopCapture() {
        serviceLogger.detachAppender(logs);
    }

    @SuppressWarnings("unchecked")
    private ReportService service(String limit) {
        ObjectProvider<ReportStorage> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(new FakeReportStorage());
        return new ReportService(repo, provider, limit);
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
    }

    @Test
    void overTheLimitWritesExactlyOneWarningWithTheExactMessage() {
        when(repo.totalBytesForClinic("c1")).thenReturn(12L * MB + MB / 2); // 12.5 MB
        ReportResponse r = service("10").upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF);

        assertThat(r).isNotNull();
        assertThat(warnings()).hasSize(1);
        assertThat(warnings().get(0).getFormattedMessage())
                .isEqualTo("STORAGE_LIMIT_EXCEEDED clinicId=c1 usedMb=12.50 limitMb=10.00");
    }

    @Test
    void atOrUnderTheLimitWritesNoWarning() {
        when(repo.totalBytesForClinic("c1")).thenReturn(10L * MB); // exactly the limit is not "above"
        service("10").upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF);
        assertThat(warnings()).isEmpty();
    }

    @Test
    void unsetOrBlankLimitSkipsTheCheckCompletely() {
        service(null).upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF);
        service("").upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF);
        service("not-a-number").upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF);
        verify(repo, never()).totalBytesForClinic(anyString());
        assertThat(warnings()).isEmpty();
    }

    @Test
    void aFailingCheckNeverFailsTheUpload() {
        when(repo.totalBytesForClinic("c1")).thenThrow(new IllegalStateException("db hiccup"));
        ReportResponse r = service("10").upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF);
        assertThat(r).isNotNull();
        assertThat(warnings()).isEmpty();
    }

    @Test
    void warningNeverContainsTheFileName() {
        when(repo.totalBytesForClinic("c1")).thenReturn(50L * MB);
        service("1").upload("c1", "p1", "secret-patient-name.pdf", ReportValidatorTest.PDF);
        assertThat(logs.list).noneMatch(e -> e.getFormattedMessage().contains("secret"));
    }
}
