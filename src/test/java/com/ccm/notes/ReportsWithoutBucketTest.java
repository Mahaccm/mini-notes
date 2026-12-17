package com.ccm.notes;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** GCS_BUCKET is not set in tests: the app starts, notes work, reports say "not configured". */
class ReportsWithoutBucketTest extends AbstractDatabaseTest {

    @Test
    void appStartsNotesWorkAndReportsAnswer503() throws Exception {
        Session s = login();
        mvc.perform(s.apply(post("/api/notes")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"hi\",\"description\":\"x\"}")).andExpect(status().isCreated());
        mvc.perform(s.apply(get("/api/notes"))).andExpect(status().isOk());
        mvc.perform(s.apply(get("/api/reports/usage"))).andExpect(status().isOk()); // DB only, no storage needed
        mvc.perform(s.apply(get("/api/reports/1/download"))).andExpect(status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .multipart("/api/reports")
                .file(new org.springframework.mock.web.MockMultipartFile("file", "a.pdf", "application/pdf",
                        "%PDF-1".getBytes()))
                .param("clinicId", "c").param("patientId", "p")
                .cookie(s.session(), s.csrf()).header("X-XSRF-TOKEN", s.csrf().getValue()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("File storage is not configured on this server"));
    }
}
