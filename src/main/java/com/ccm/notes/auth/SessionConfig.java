package com.ccm.notes.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

// The login session cookie: HttpOnly (JavaScript cannot read it), SameSite=Lax, and Secure
// (HTTPS only) whenever app.cookies.secure=true, which the cloud profile sets.
@Configuration
class SessionConfig {

    @Bean
    CookieSerializer cookieSerializer(@Value("${app.cookies.secure:false}") boolean secure) {
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName("SESSION");
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(secure);
        serializer.setSameSite("Lax");
        return serializer;
    }
}
