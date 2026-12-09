package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;

@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingTest extends AbstractDatabaseTest {

    @Test
    void logsRequestMetadataButNeverContentOrSecrets(CapturedOutput output) throws Exception {
        Session s = login();
        String secretTitle = "SECRET-TITLE-" + System.nanoTime();
        String secretDescription = "SECRET-DESCRIPTION-" + System.nanoTime();
        mvc.perform(s.apply(post("/api/notes")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + secretTitle + "\",\"description\":\"" + secretDescription + "\"}"));
        mvc.perform(s.apply(get("/api/notes")).header("X-Request-Id", "test-request-0001"));
        mvc.perform(post("/api/notes").contentType(MediaType.APPLICATION_JSON).content("{}")); // anonymous -> 403/401

        String logs = output.getAll();
        assertThat(logs).contains("request method=POST route=/api/notes status=201");
        assertThat(logs).contains("noteId=");
        assertThat(logs).contains("durationMs=");
        assertThat(logs).contains("request method=GET route=/api/notes status=200");
        assertThat(logs).contains("requestId=test-request-0001"); // client-supplied safe id is reused

        assertThat(logs).doesNotContain(secretTitle).doesNotContain(secretDescription);
        assertThat(logs).doesNotContain(TestDatabase.PASSWORD_FOR_LOGIN);
        assertThat(logs).doesNotContain(s.session().getValue()).doesNotContain(s.csrf().getValue());
        assertThat(logs).doesNotContain("Hibernate:"); // SQL logging is off
    }
}
