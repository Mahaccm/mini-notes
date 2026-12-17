package com.ccm.notes.reports;

import java.io.IOException;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.ccm.notes.InvalidRequestException;

// /api/reports/** needs a login (SecurityConfig) and a CSRF token on POST/DELETE, like notes.
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReportResponse> upload(@RequestParam("clinicId") String clinicId,
                                                 @RequestParam("patientId") String patientId,
                                                 @RequestParam("file") MultipartFile file) throws IOException {
        if (file.getSize() > ReportValidator.MAX_BYTES) {
            throw new InvalidRequestException("The file is larger than 10 MB");
        }
        ReportResponse created = service.upload(clinicId, patientId, file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public List<ReportResponse> list(@RequestParam(name = "clinicId", required = false) String clinicId) {
        return service.list(clinicId);
    }

    @GetMapping("/usage")
    public List<ClinicUsage> usage(@RequestParam(name = "sort", defaultValue = "clinicId") String sort,
                                   @RequestParam(name = "dir", defaultValue = "asc") String dir) {
        return service.usage(sort, dir);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable("id") Long id) {
        ReportService.Download d = service.download(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(d.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(d.content());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
