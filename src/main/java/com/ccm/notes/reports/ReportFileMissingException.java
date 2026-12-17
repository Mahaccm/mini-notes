package com.ccm.notes.reports;

public class ReportFileMissingException extends RuntimeException {
    public ReportFileMissingException() {
        super("The file is missing from storage");
    }
}
