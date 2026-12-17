package com.ccm.notes.reports;

// Raw per-clinic totals straight from the database (bytes). ClinicUsage is the API shape.
public record ClinicUsageRow(String clinicId, long fileCount, long totalBytes) {
}
