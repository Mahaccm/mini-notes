package com.ccm.notes.reports;

// One line of the Storage Usage view.
public record ClinicUsage(String clinicId, long fileCount, double totalMb) {
}
