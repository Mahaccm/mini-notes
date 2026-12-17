package com.ccm.notes.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;

import com.ccm.notes.AbstractDatabaseTest;

import jakarta.servlet.http.Cookie;

/** Whole app + real test database, with the bucket replaced by FakeReportStorage. */
@Import(ReportsApiTest.FakeStorageConfig.class)
class ReportsApiTest extends AbstractDatabaseTest {

    @TestConfiguration
    static class FakeStorageConfig {
        @Bean
        FakeReportStorage reportStorage() {
            return new FakeReportStorage();
        }
    }

    @Autowired ReportRepository reports;
    @Autowired FakeReportStorage storage;
    private Session session;

    @BeforeEach
    void setUp() throws Exception {
        reports.deleteAll();
        storage.objects.clear();
        storage.types.clear();
        session = login();
    }

    private org.springframework.test.web.servlet.ResultActions upload(String clinic, String patient,
            String name, byte[] content) throws Exception {
        return mvc.perform(multipart("/api/reports")
                .file(new MockMultipartFile("file", name, "application/octet-stream", content))
                .param("clinicId", clinic).param("patientId", patient)
                .cookie(session.session(), session.csrf()).header("X-XSRF-TOKEN", session.csrf().getValue()));
    }

    @Test
    void uploadListDownloadDeleteRoundTrip() throws Exception {
        String body = upload("c1", "p1", "scan.pdf", ReportValidatorTest.PDF).andExpect(status().isCreated())
                .andExpect(jsonPath("$.clinicId").value("c1"))
                .andExpect(jsonPath("$.gcsPath").doesNotExist()) // storage path is never exposed
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
        assertThat(storage.objects).hasSize(1);
        assertThat(storage.objects.keySet().iterator().next()).startsWith("clinic_c1/patient_p1/");

        mvc.perform(session.apply(get("/api/reports?clinicId=c1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(session.apply(get("/api/reports?clinicId=other"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(session.apply(get("/api/reports/" + id + "/download"))).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")));

        mvc.perform(session.apply(delete("/api/reports/" + id))).andExpect(status().isNoContent());
        assertThat(reports.count()).isZero();
        assertThat(storage.objects).isEmpty();
        mvc.perform(session.apply(delete("/api/reports/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void usageViewTotalsPerClinicAndSorts() throws Exception {
        upload("b", "p", "1.pdf", ReportValidatorTest.PDF).andExpect(status().isCreated());
        upload("b", "p", "2.png", ReportValidatorTest.PNG).andExpect(status().isCreated());
        upload("a", "p", "3.jpg", ReportValidatorTest.JPG).andExpect(status().isCreated());

        mvc.perform(session.apply(get("/api/reports/usage?sort=fileCount&dir=desc"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].clinicId").value("b"))
                .andExpect(jsonPath("$[0].fileCount").value(2))
                .andExpect(jsonPath("$[1].clinicId").value("a"));
        mvc.perform(session.apply(get("/api/reports/usage?sort=clinicId&dir=asc")))
                .andExpect(jsonPath("$[0].clinicId").value("a"));
        mvc.perform(session.apply(get("/api/reports/usage?sort=bogus"))).andExpect(status().isBadRequest());
    }

    @Test
    void badUploadsAreRejectedAndStoreNothing() throws Exception {
        upload("bad id", "p", "a.pdf", ReportValidatorTest.PDF).andExpect(status().isBadRequest());
        upload("c", "p", "a.pdf", "<html>".getBytes()).andExpect(status().isBadRequest());
        upload("c", "p", "a.txt", "hello".getBytes()).andExpect(status().isBadRequest());
        byte[] tooBig = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(ReportValidatorTest.PDF, 0, tooBig, 0, 5);
        upload("c", "p", "a.pdf", tooBig).andExpect(status().isBadRequest());
        assertThat(storage.objects).isEmpty();
        assertThat(reports.count()).isZero();
    }

    @Test
    void loginAndCsrfAreRequired() throws Exception {
        mvc.perform(get("/api/reports")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/reports/usage")).andExpect(status().isUnauthorized());
        // logged in but no CSRF header
        mvc.perform(multipart("/api/reports")
                .file(new MockMultipartFile("file", "a.pdf", "application/pdf", ReportValidatorTest.PDF))
                .param("clinicId", "c").param("patientId", "p")
                .cookie(session.session(), session.csrf())).andExpect(status().isForbidden());
        mvc.perform(session.applyWithoutCsrfHeader(delete("/api/reports/1"))).andExpect(status().isForbidden());
        // not logged in at all (anonymous CSRF only)
        Cookie csrf = anonymousCsrfCookie();
        mvc.perform(multipart("/api/reports").file(new MockMultipartFile("file", "a.pdf", "application/pdf",
                ReportValidatorTest.PDF)).param("clinicId", "c").param("patientId", "p")
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isUnauthorized());
        assertThat(storage.objects).isEmpty();
    }
}
