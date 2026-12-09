package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.http.Cookie;

class AuthenticationTest extends AbstractDatabaseTest {

    @Test
    void everyNotesApiRejectsAnonymousRequestsWithJson401() throws Exception {
        Cookie csrf = anonymousCsrfCookie(); // with a valid CSRF token the answer must still be 401, not 403
        mvc.perform(get("/api/notes")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(post("/api/notes").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\"}")
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/notes/1").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\"}")
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/notes/1").cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void anonymousPageRequestIsRedirectedToLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login.html")));
        mvc.perform(get("/script.js")).andExpect(status().is3xxRedirection());
    }

    @Test
    void loginRequiresCsrfToken() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .param("username", TestDatabase.USERNAME_FOR_LOGIN)
                        .param("password", TestDatabase.PASSWORD_FOR_LOGIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        Cookie csrf = anonymousCsrfCookie();
        mvc.perform(post("/api/auth/login").param("username", TestDatabase.USERNAME_FOR_LOGIN)
                        .param("password", "definitely-wrong-password")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Incorrect username or password"));
    }

    @Test
    void loginGivesHttpOnlySameSiteSessionCookieStoredInPostgres() throws Exception {
        Cookie csrf = anonymousCsrfCookie();
        MockHttpServletResponse r = mvc.perform(post("/api/auth/login")
                        .param("username", TestDatabase.USERNAME_FOR_LOGIN)
                        .param("password", TestDatabase.PASSWORD_FOR_LOGIN)
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk()).andReturn().getResponse();

        String setCookie = r.getHeaders("Set-Cookie").stream().filter(h -> h.startsWith("SESSION="))
                .findFirst().orElseThrow();
        assertThat(setCookie).contains("HttpOnly").containsIgnoringCase("SameSite=Lax");

        // The session really lives in PostgreSQL (so it survives across Cloud Run instances).
        try (Connection c = TestDatabase.connection(); Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("select count(*) from spring_session where principal_name = '"
                        + TestDatabase.USERNAME_FOR_LOGIN + "'")) {
            rs.next();
            assertThat(rs.getInt(1)).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void loggedInUserCanCallApiAndMeEndpoint() throws Exception {
        Session s = login();
        mvc.perform(s.apply(get("/api/auth/me"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(TestDatabase.USERNAME_FOR_LOGIN));
        mvc.perform(s.apply(get("/api/notes"))).andExpect(status().isOk());
    }

    @Test
    void logoutNeedsCsrfAndEndsTheSession() throws Exception {
        Session s = login();
        mvc.perform(s.applyWithoutCsrfHeader(post("/api/auth/logout"))).andExpect(status().isForbidden());
        mvc.perform(s.apply(get("/api/notes"))).andExpect(status().isOk()); // still logged in

        mvc.perform(s.apply(post("/api/auth/logout"))).andExpect(status().isOk());
        mvc.perform(s.apply(get("/api/notes"))).andExpect(status().isUnauthorized());
    }

    @Test
    void writesWithoutCsrfHeaderAreRejectedEvenWhenLoggedIn() throws Exception {
        Session s = login();
        mvc.perform(s.applyWithoutCsrfHeader(post("/api/notes")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(s.applyWithoutCsrfHeader(delete("/api/notes/1"))).andExpect(status().isForbidden());
    }

    @Test
    void noPermissiveCorsHeaders() throws Exception {
        Session s = login();
        MockHttpServletResponse r = mvc.perform(s.apply(get("/api/notes")).header("Origin", "https://evil.example"))
                .andReturn().getResponse();
        assertThat(r.getHeader("Access-Control-Allow-Origin")).isNull();
        MockHttpServletResponse pre = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .options("/api/notes").header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "DELETE")).andReturn().getResponse();
        assertThat(pre.getHeader("Access-Control-Allow-Origin")).isNull();
    }
}
