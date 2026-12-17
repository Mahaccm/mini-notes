package com.ccm.notes.reports;

public class StorageNotConfiguredException extends RuntimeException {
    public StorageNotConfiguredException() {
        super("File storage is not configured on this server");
    }
}
