package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Only static CSS/JS/images may be cached (1 hour). HTML, login and every API answer stay no-store. */
class CacheHeadersTest extends AbstractDatabaseTest {

    private MockHttpServletResponse call(MockHttpServletRequestBuilder b) throws Exception {
        return mvc.perform(b).andReturn().getResponse();
    }

    private static void assertCacheable(MockHttpServletResponse r) {
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader("Cache-Control")).contains("max-age=3600").doesNotContain("no-store");
    }

    private static void assertNoStore(MockHttpServletResponse r) {
        assertThat(r.getHeader("Cache-Control")).contains("no-store");
        assertThat(r.getHeader("Cache-Control")).doesNotContain("max-age=3600");
    }

    @Test
    void staticCssAndJsAreCacheableForOneHour() throws Exception {
        assertCacheable(call(get("/style.css")));
        assertCacheable(call(get("/login.js")));
        assertCacheable(call(get("/common.js")));
        Session s = login();
        assertCacheable(call(s.apply(get("/script.js"))));
        assertCacheable(call(s.apply(get("/reports.js"))));
    }

    @Test
    void htmlPagesStayNoStore() throws Exception {
        assertNoStore(call(get("/login.html")));
        Session s = login();
        assertNoStore(call(s.apply(get("/index.html"))));
        assertNoStore(call(s.apply(get("/reports.html"))));
        assertNoStore(call(s.apply(get("/"))));
    }

    @Test
    void apiAndLoginResponsesStayNoStore() throws Exception {
        Session s = login();
        assertNoStore(call(s.apply(get("/api/notes"))));
        assertNoStore(call(s.apply(get("/api/reports"))));
        assertNoStore(call(s.apply(get("/api/reports/usage"))));
        assertNoStore(call(s.apply(get("/api/auth/me"))));
        assertNoStore(call(get("/api/notes"))); // 401 without a login
        // the login request itself
        var csrf = anonymousCsrfCookie();
        assertNoStore(call(post("/api/auth/login")
                .param("username", TestDatabase.USERNAME_FOR_LOGIN).param("password", TestDatabase.PASSWORD_FOR_LOGIN)
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())));
        assertNoStore(call(s.apply(post("/api/notes")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"description\":\"d\"}")));
    }

    @Test
    void aProtectedScriptWithoutLoginIsRedirectedAndNotCached() throws Exception {
        MockHttpServletResponse r = mvc.perform(get("/reports.js")).andExpect(status().is3xxRedirection())
                .andReturn().getResponse();
        assertNoStore(r);
    }
}
