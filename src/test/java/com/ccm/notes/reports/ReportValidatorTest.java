package com.ccm.notes.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.ccm.notes.InvalidRequestException;

class ReportValidatorTest {

    static final byte[] PDF = "%PDF-1.7 hello".getBytes();
    static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0};

    @ParameterizedTest
    @ValueSource(strings = {"a", "clinic-1", "Clinic_01", "A1-b2_c3", "123456789012345678901234567890123456789"})
    void acceptsValidIds(String id) {
        assertThat(ReportValidator.validId(id, "clinicId")).isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "a b", "../x", "a/b", "a\\b", "a.b", "é", "a;b", "a\nb",
            "12345678901234567890123456789012345678901"}) // 41 chars
    void rejectsInvalidIds(String id) {
        assertThatThrownBy(() -> ReportValidator.validId(id, "clinicId")).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void rejectsNullId() {
        assertThatThrownBy(() -> ReportValidator.validId(null, "patientId")).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void acceptsRealFilesOfThe3Types() {
        assertThat(ReportValidator.validateFile("a.pdf", PDF)).isEqualTo("application/pdf");
        assertThat(ReportValidator.validateFile("a.JPG", JPG)).isEqualTo("image/jpeg");
        assertThat(ReportValidator.validateFile("a.jpeg", JPG)).isEqualTo("image/jpeg");
        assertThat(ReportValidator.validateFile("a.png", PNG)).isEqualTo("image/png");
    }

    @Test
    void rejectsWrongExtension() {
        assertThatThrownBy(() -> ReportValidator.validateFile("a.exe", PDF)).hasMessageContaining("Only PDF");
        assertThatThrownBy(() -> ReportValidator.validateFile("noextension", PDF)).hasMessageContaining("Only PDF");
        assertThatThrownBy(() -> ReportValidator.validateFile(null, PDF)).hasMessageContaining("Only PDF");
    }

    @Test
    void rejectsContentThatDoesNotMatchTheExtension() {
        // a text/script file renamed to .pdf, and a real PNG renamed to .pdf
        assertThatThrownBy(() -> ReportValidator.validateFile("a.pdf", "<script>alert(1)</script>".getBytes()))
                .hasMessageContaining("does not match");
        assertThatThrownBy(() -> ReportValidator.validateFile("a.pdf", PNG)).hasMessageContaining("does not match");
        assertThatThrownBy(() -> ReportValidator.validateFile("a.png", JPG)).hasMessageContaining("does not match");
    }

    @Test
    void rejectsEmptyAndTooLarge() {
        assertThatThrownBy(() -> ReportValidator.validateFile("a.pdf", new byte[0])).hasMessageContaining("choose a file");
        byte[] exactly = new byte[(int) ReportValidator.MAX_BYTES];
        System.arraycopy(PDF, 0, exactly, 0, PDF.length);
        assertThat(ReportValidator.validateFile("a.pdf", exactly)).isEqualTo("application/pdf"); // 10 MB is allowed
        byte[] over = new byte[(int) ReportValidator.MAX_BYTES + 1];
        System.arraycopy(PDF, 0, over, 0, PDF.length);
        assertThatThrownBy(() -> ReportValidator.validateFile("a.pdf", over)).hasMessageContaining("10 MB");
    }

    @Test
    void sanitizesFileNames() {
        assertThat(ReportValidator.sanitizeFileName("my report (1).pdf")).isEqualTo("my_report__1_.pdf");
        assertThat(ReportValidator.sanitizeFileName("../../etc/passwd.pdf")).isEqualTo("passwd.pdf");
        assertThat(ReportValidator.sanitizeFileName("C:\\Users\\x\\scan.png")).isEqualTo("scan.png");
        assertThat(ReportValidator.sanitizeFileName("...hidden.pdf")).isEqualTo("hidden.pdf");
        assertThat(ReportValidator.sanitizeFileName("")).isEqualTo("file");
        assertThat(ReportValidator.sanitizeFileName(null)).isEqualTo("file");
        String longName = "a".repeat(300) + ".pdf";
        String cut = ReportValidator.sanitizeFileName(longName);
        assertThat(cut).hasSize(100).endsWith(".pdf");
    }

    @Test
    void objectPathHasTheRequiredFormat() {
        UUID id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        assertThat(ReportValidator.objectPath("c1", "p-2", id, "scan.pdf"))
                .isEqualTo("clinic_c1/patient_p-2/123e4567-e89b-12d3-a456-426614174000-scan.pdf");
    }
}
