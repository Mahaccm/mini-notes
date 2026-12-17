package com.ccm.notes;

import java.time.Duration;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Browser caching, for static CSS, JS and images ONLY: "Cache-Control: public, max-age=3600".
// Everything else keeps Spring Security's default "no-cache, no-store, max-age=0, must-revalidate":
// HTML pages, the login page, all /api/** responses, redirects and errors. Spring Security leaves a
// Cache-Control header alone when a handler already set one, so only these file types are affected.
// A request that is not allowed (for example a protected file without a login) never reaches this
// handler, so it is answered with no-store as before.
@Configuration
class StaticCacheConfig implements WebMvcConfigurer {

    static final String[] CACHEABLE = {
            "/*.css", "/*.js", "/*.png", "/*.jpg", "/*.jpeg", "/*.gif", "/*.svg", "/*.webp", "/*.ico"
    };

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(CACHEABLE)
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic());
    }
}
