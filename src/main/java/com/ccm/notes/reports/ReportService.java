package com.ccm.notes.reports;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import com.ccm.notes.InvalidRequestException;

// Upload / list / download / delete / usage. Logs IDs and byte sizes only: never file names or contents.
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);
    static final int MAX_LIST = 500;
    private static final double BYTES_PER_MB = 1024.0 * 1024.0;

    private final ReportRepository repository;
    private final ObjectProvider<ReportStorage> storageProvider;

    private final Double clinicLimitMb; // null = no limit configured: the check is skipped

    public ReportService(ReportRepository repository, ObjectProvider<ReportStorage> storageProvider) {
        this(repository, storageProvider, null);
    }

    @Autowired
    public ReportService(ReportRepository repository, ObjectProvider<ReportStorage> storageProvider,
            @Value("${app.reports.clinic-limit-mb:}") String clinicLimitMb) {
        this.repository = repository;
        this.storageProvider = storageProvider;
        this.clinicLimitMb = parseLimit(clinicLimitMb);
    }

    private static Double parseLimit(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Double.valueOf(value.trim());
        } catch (NumberFormatException e) {
            log.info("CLINIC_LIMIT_MB is not a number, storage limit check is off");
            return null;
        }
    }

    private ReportStorage storage() {
        ReportStorage s = storageProvider.getIfAvailable();
        if (s == null) {
            throw new StorageNotConfiguredException();
        }
        return s;
    }

    public ReportResponse upload(String clinicId, String patientId, String originalName, byte[] content) {
        ReportStorage storage = storage();
        ReportValidator.validId(clinicId, "clinicId");
        ReportValidator.validId(patientId, "patientId");
        String contentType = ReportValidator.validateFile(originalName, content);
        String safeName = ReportValidator.sanitizeFileName(originalName);
        String path = ReportValidator.objectPath(clinicId, patientId, UUID.randomUUID(), safeName);

        storage.upload(path, contentType, content);

        Report report = new Report();
        report.setClinicId(clinicId);
        report.setPatientId(patientId);
        report.setFileName(safeName);
        report.setContentType(contentType);
        report.setGcsPath(path);
        report.setSizeBytes(content.length);
        Report saved;
        try {
            saved = repository.save(report);
        } catch (RuntimeException e) {
            // The file is in the bucket but there is no row: remove it so nothing is orphaned.
            try {
                storage.delete(path);
            } catch (RuntimeException cleanupFailure) {
                log.error("Could not remove uploaded object after database failure clinicId={} patientId={} sizeBytes={}",
                        clinicId, patientId, content.length, cleanupFailure);
            }
            throw e;
        }
        MDC.put("reportId", String.valueOf(saved.getId()));
        log.info("report uploaded reportId={} clinicId={} patientId={} sizeBytes={}",
                saved.getId(), clinicId, patientId, content.length);
        warnIfOverClinicLimit(clinicId);
        return ReportResponse.from(saved);
    }

    // Never lets a problem here fail the upload: the file is already stored and saved.
    private void warnIfOverClinicLimit(String clinicId) {
        if (clinicLimitMb == null) {
            return;
        }
        try {
            long usedBytes = repository.totalBytesForClinic(clinicId);
            if (usedBytes > clinicLimitMb * BYTES_PER_MB) {
                log.warn("STORAGE_LIMIT_EXCEEDED clinicId={} usedMb={} limitMb={}", clinicId,
                        String.format(Locale.ROOT, "%.2f", usedBytes / BYTES_PER_MB),
                        String.format(Locale.ROOT, "%.2f", clinicLimitMb));
            }
        } catch (RuntimeException e) {
            log.info("storage limit check skipped clinicId={}", clinicId);
        }
    }

    public List<ReportResponse> list(String clinicId) {
        var limit = PageRequest.of(0, MAX_LIST);
        List<Report> rows = clinicId == null || clinicId.isBlank()
                ? repository.findAllByOrderByUploadedAtDescIdDesc(limit)
                : repository.findByClinicIdOrderByUploadedAtDescIdDesc(
                        ReportValidator.validId(clinicId, "clinicId"), limit);
        return rows.stream().map(ReportResponse::from).toList();
    }

    public record Download(String fileName, String contentType, byte[] content) {
    }

    public Download download(Long id) {
        MDC.put("reportId", String.valueOf(id));
        Report r = repository.findById(id).orElseThrow(ReportNotFoundException::new);
        byte[] content = storage().download(r.getGcsPath());
        log.info("report downloaded reportId={} clinicId={} sizeBytes={}", id, r.getClinicId(), content.length);
        return new Download(r.getFileName(), r.getContentType(), content);
    }

    // The row goes first: if the object delete then fails we are left with an unreferenced object
    // (harmless, logged) rather than a row that points at nothing.
    public void delete(Long id) {
        MDC.put("reportId", String.valueOf(id));
        ReportStorage storage = storage();
        Report r = repository.findById(id).orElseThrow(ReportNotFoundException::new);
        repository.delete(r);
        try {
            storage.delete(r.getGcsPath());
        } catch (RuntimeException e) {
            log.error("Report row deleted but object delete failed reportId={} clinicId={} sizeBytes={}",
                    id, r.getClinicId(), r.getSizeBytes(), e);
            throw e;
        }
        log.info("report deleted reportId={} clinicId={} sizeBytes={}", id, r.getClinicId(), r.getSizeBytes());
    }

    /** sort: clinicId | fileCount | totalMb. dir: asc | desc. */
    public List<ClinicUsage> usage(String sort, String dir) {
        String s = sort == null || sort.isBlank() ? "clinicId" : sort;
        String d = dir == null || dir.isBlank() ? "asc" : dir.toLowerCase(Locale.ROOT);
        if (!d.equals("asc") && !d.equals("desc")) {
            throw new InvalidRequestException("dir must be asc or desc");
        }
        Comparator<ClinicUsageRow> cmp = switch (s) {
            case "clinicId" -> Comparator.comparing(ClinicUsageRow::clinicId);
            case "fileCount" -> Comparator.comparingLong(ClinicUsageRow::fileCount);
            case "totalMb" -> Comparator.comparingLong(ClinicUsageRow::totalBytes);
            default -> throw new InvalidRequestException("sort must be clinicId, fileCount or totalMb");
        };
        if (d.equals("desc")) {
            cmp = cmp.reversed();
        }
        // Tie-break on clinicId so the order is always deterministic.
        cmp = cmp.thenComparing(ClinicUsageRow::clinicId);
        return toUsage(repository.usageByClinic(), cmp);
    }

    static List<ClinicUsage> toUsage(List<ClinicUsageRow> rows, Comparator<ClinicUsageRow> cmp) {
        return rows.stream().sorted(cmp)
                .map(r -> new ClinicUsage(r.clinicId(), r.fileCount(), roundMb(r.totalBytes())))
                .toList();
    }

    static double roundMb(long bytes) {
        return Math.round(bytes / BYTES_PER_MB * 100.0) / 100.0;
    }
}
