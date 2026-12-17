package com.ccm.notes.reports;

// The only thing the rest of the app knows about file storage. The real one talks to Google Cloud
// Storage; tests use a fake in memory. Implementations must never log file names or contents.
public interface ReportStorage {

    void upload(String path, String contentType, byte[] content);

    /** @throws ReportFileMissingException if the object does not exist */
    byte[] download(String path);

    /** Deleting an object that is already gone is not an error. */
    void delete(String path);
}
