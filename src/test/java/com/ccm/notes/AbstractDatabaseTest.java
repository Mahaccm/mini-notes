package com.ccm.notes;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import jakarta.servlet.http.Cookie;

/** Base class for tests that start the whole app against the isolated test database. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractDatabaseTest {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected NoteRepository notes;

    @BeforeAll
    static void requireDatabase() {
        Assumptions.assumeTrue(TestDatabase.available(), () -> "SKIPPED: " + TestDatabase.skipReason());
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (!TestDatabase.available()) return;
        registry.add("spring.datasource.url", TestDatabase::url);
        registry.add("spring.datasource.username", TestDatabase::user);
        registry.add("spring.datasource.password", () -> TestDatabase.password() == null ? "" : TestDatabase.password());
        registry.add("app.flyway.migrate-on-startup", () -> "true"); // throwaway DB only
        registry.add("app.bootstrap.username", () -> TestDatabase.USERNAME_FOR_LOGIN);
        registry.add("app.bootstrap.password", () -> TestDatabase.PASSWORD_FOR_LOGIN);
    }

    @BeforeEach
    void cleanNotes() {
        notes.deleteAll();
    }

    /** A logged-in browser: session cookie + CSRF cookie. */
    public record Session(Cookie session, Cookie csrf) {
        public MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder b) {
            return b.cookie(session, csrf).header("X-XSRF-TOKEN", csrf.getValue());
        }

        public MockHttpServletRequestBuilder applyWithoutCsrfHeader(MockHttpServletRequestBuilder b) {
            return b.cookie(session, csrf);
        }
    }

    /** Fetches an anonymous CSRF cookie the same way the browser does (by loading a page). */
    protected Cookie anonymousCsrfCookie() throws Exception {
        MockHttpServletResponse r = mvc.perform(get("/login.html")).andExpect(status().isOk())
                .andReturn().getResponse();
        Cookie csrf = r.getCookie("XSRF-TOKEN");
        if (csrf == null) throw new AssertionError("login page did not set the XSRF-TOKEN cookie");
        return csrf;
    }

    protected Session login() throws Exception {
        Cookie csrf = anonymousCsrfCookie();
        MockHttpServletResponse r = mvc.perform(post("/api/auth/login")
                        .param("username", TestDatabase.USERNAME_FOR_LOGIN)
                        .param("password", TestDatabase.PASSWORD_FOR_LOGIN)
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk()).andReturn().getResponse();
        Cookie session = r.getCookie("SESSION");
        if (session == null) throw new AssertionError("login did not set the SESSION cookie");
        // Login rotates the CSRF token: the old cookie is cleared and a new one is issued on the
        // next request (in the browser: when the page reloads after login). Do the same here.
        MockHttpServletResponse next = mvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isOk()).andReturn().getResponse();
        Cookie newCsrf = next.getCookie("XSRF-TOKEN");
        if (newCsrf == null || newCsrf.getValue().isEmpty()) {
            throw new AssertionError("no new XSRF-TOKEN cookie after login");
        }
        return new Session(session, newCsrf);
    }
}
