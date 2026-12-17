package com.ccm.notes.reports;

import java.time.Instant;

public record ReportResponse(Long id, String clinicId, String patientId, String fileName,
        String contentType, long sizeBytes, Instant uploadedAt) {

    static ReportResponse from(Report r) {
        return new ReportResponse(r.getId(), r.getClinicId(), r.getPatientId(), r.getFileName(),
                r.getContentType(), r.getSizeBytes(), r.getUploadedAt());
    }
}
