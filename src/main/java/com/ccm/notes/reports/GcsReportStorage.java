package com.ccm.notes.reports;

import java.util.function.Supplier;

import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import com.google.cloud.storage.StorageOptions;

// Google Cloud Storage implementation. Credentials come from Application Default Credentials
// (on Cloud Run: the service's runtime service account). No key files. The bucket is private and
// we never create public or signed URLs: downloads are streamed through the app.
// The client is created on first use, so a missing credential never stops the app from starting.
public class GcsReportStorage implements ReportStorage {

    private final String bucket;
    private final Supplier<Storage> clientFactory;
    private volatile Storage client;

    public GcsReportStorage(String bucket) {
        this(bucket, () -> StorageOptions.getDefaultInstance().getService());
    }

    GcsReportStorage(String bucket, Supplier<Storage> clientFactory) {
        this.bucket = bucket;
        this.clientFactory = clientFactory;
    }

    private Storage client() {
        Storage c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    client = clientFactory.get();
                }
                c = client;
            }
        }
        return c;
    }

    @Override
    public void upload(String path, String contentType, byte[] content) {
        BlobInfo info = BlobInfo.newBuilder(BlobId.of(bucket, path)).setContentType(contentType).build();
        client().create(info, content);
    }

    @Override
    public byte[] download(String path) {
        try {
            return client().readAllBytes(BlobId.of(bucket, path));
        } catch (StorageException e) {
            if (e.getCode() == 404) {
                throw new ReportFileMissingException();
            }
            throw e;
        }
    }

    @Override
    public void delete(String path) {
        client().delete(BlobId.of(bucket, path)); // returns false if already gone: fine
    }
}
