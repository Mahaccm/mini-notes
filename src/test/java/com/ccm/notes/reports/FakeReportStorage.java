package com.ccm.notes.reports;

import java.util.LinkedHashMap;
import java.util.Map;

/** In-memory stand-in for Google Cloud Storage. Tests never make real GCS calls. */
public class FakeReportStorage implements ReportStorage {

    public final Map<String, byte[]> objects = new LinkedHashMap<>();
    public final Map<String, String> types = new LinkedHashMap<>();

    @Override
    public void upload(String path, String contentType, byte[] content) {
        objects.put(path, content);
        types.put(path, contentType);
    }

    @Override
    public byte[] download(String path) {
        byte[] c = objects.get(path);
        if (c == null) throw new ReportFileMissingException();
        return c;
    }

    @Override
    public void delete(String path) {
        objects.remove(path);
        types.remove(path);
    }
}
