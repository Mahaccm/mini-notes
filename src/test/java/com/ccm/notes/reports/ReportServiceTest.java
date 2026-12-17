package com.ccm.notes.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Service logic with a fake bucket and a mocked repository: no database, no GCS. */
class ReportServiceTest {

    private final FakeReportStorage storage = new FakeReportStorage();
    private final ReportRepository repo = mock(ReportRepository.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<ReportStorage> provider = mock(ObjectProvider.class);
    private final ReportService service = new ReportService(repo, provider);

    ReportServiceTest() {
        when(provider.getIfAvailable()).thenReturn(storage);
    }

    @Test
    void uploadStoresObjectAtTheRequiredPathAndRow() {
        when(repo.save(any(Report.class))).thenAnswer(i -> i.getArgument(0));
        ReportResponse r = service.upload("clinic-1", "pat_9", "Lab Result.pdf", ReportValidatorTest.PDF);

        assertThat(storage.objects).hasSize(1);
        String path = storage.objects.keySet().iterator().next();
        assertThat(path).matches(Pattern.compile(
                "clinic_clinic-1/patient_pat_9/[0-9a-f-]{36}-Lab_Result\\.pdf"));
        assertThat(storage.types.get(path)).isEqualTo("application/pdf");
        assertThat(r.sizeBytes()).isEqualTo(ReportValidatorTest.PDF.length);
        assertThat(r.fileName()).isEqualTo("Lab_Result.pdf");
    }

    @Test
    void invalidUploadTouchesNothing() {
        assertThatThrownBy(() -> service.upload("bad id", "p", "a.pdf", ReportValidatorTest.PDF)).isNotNull();
        assertThatThrownBy(() -> service.upload("c", "p", "a.pdf", "not a pdf".getBytes())).isNotNull();
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void uploadedObjectIsDeletedWhenTheDatabaseInsertFails() {
        when(repo.save(any(Report.class))).thenThrow(new IllegalStateException("db down"));
        assertThatThrownBy(() -> service.upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF))
                .isInstanceOf(IllegalStateException.class);
        assertThat(storage.objects).isEmpty(); // rolled back
    }

    @Test
    void failingCleanupDoesNotHideTheOriginalDatabaseError() {
        ReportStorage broken = new FakeReportStorage() {
            @Override public void delete(String path) { throw new RuntimeException("gcs down"); }
        };
        when(provider.getIfAvailable()).thenReturn(broken);
        when(repo.save(any(Report.class))).thenThrow(new IllegalStateException("db down"));
        assertThatThrownBy(() -> service.upload("c1", "p1", "a.pdf", ReportValidatorTest.PDF))
                .isInstanceOf(IllegalStateException.class).hasMessage("db down");
    }

    @Test
    void withoutABucketEveryCallSaysNotConfigured() {
        when(provider.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(() -> service.upload("c", "p", "a.pdf", ReportValidatorTest.PDF))
                .isInstanceOf(StorageNotConfiguredException.class);
        assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(StorageNotConfiguredException.class);
    }

    // ---------- usage totals ----------

    private static final List<ClinicUsageRow> ROWS = List.of(
            new ClinicUsageRow("b", 3, 3L * 1024 * 1024),          // 3.00 MB
            new ClinicUsageRow("a", 1, 524_288),                    // 0.50 MB
            new ClinicUsageRow("c", 2, 1_572_864 + 10_000));        // 1.51 MB

    @Test
    void usageConvertsBytesToMbRoundedToTwoDecimals() {
        assertThat(ReportService.roundMb(0)).isEqualTo(0.0);
        assertThat(ReportService.roundMb(1024 * 1024)).isEqualTo(1.0);
        assertThat(ReportService.roundMb(524_288)).isEqualTo(0.5);
        assertThat(ReportService.roundMb(1_582_864)).isEqualTo(1.51);
    }

    @Test
    void usageSortsBothWays() {
        when(repo.usageByClinic()).thenReturn(ROWS);
        assertThat(names(service.usage("clinicId", "asc"))).containsExactly("a", "b", "c");
        assertThat(names(service.usage("clinicId", "desc"))).containsExactly("c", "b", "a");
        assertThat(names(service.usage("fileCount", "asc"))).containsExactly("a", "c", "b");
        assertThat(names(service.usage("fileCount", "desc"))).containsExactly("b", "c", "a");
        assertThat(names(service.usage("totalMb", "asc"))).containsExactly("a", "c", "b");
        assertThat(names(service.usage("totalMb", "DESC"))).containsExactly("b", "c", "a");
        ClinicUsage first = service.usage("totalMb", "desc").get(0);
        assertThat(first.totalMb()).isEqualTo(3.0);
        assertThat(first.fileCount()).isEqualTo(3);
    }

    @Test
    void usageRejectsUnknownSortOrDirection() {
        assertThatThrownBy(() -> service.usage("nope", "asc")).hasMessageContaining("sort must be");
        assertThatThrownBy(() -> service.usage("clinicId", "sideways")).hasMessageContaining("dir must be");
    }

    @Test
    void equalValuesFallBackToClinicIdOrder() {
        var tied = List.of(new ClinicUsageRow("z", 1, 10), new ClinicUsageRow("m", 1, 10));
        var out = ReportService.toUsage(tied, Comparator.comparingLong(ClinicUsageRow::fileCount)
                .thenComparing(ClinicUsageRow::clinicId));
        assertThat(names(out)).containsExactly("m", "z");
    }

    private static List<String> names(List<ClinicUsage> u) {
        return u.stream().map(ClinicUsage::clinicId).toList();
    }
}
