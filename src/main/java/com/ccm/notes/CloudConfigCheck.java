package com.ccm.notes;

import java.util.List;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

// In the "cloud" profile, refuse to start unless every database setting was supplied explicitly.
// (Spring Boot would otherwise leave an unresolved ${DB_NAME} as literal text and fail later with a
// confusing connector error.) Only the NAMES of missing settings are reported, never values.
public class CloudConfigCheck implements EnvironmentPostProcessor {

    static final List<String> REQUIRED = List.of(
            "INSTANCE_CONNECTION_NAME", "DB_NAME", "DB_USERNAME", "DB_PASSWORD");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.acceptsProfiles(Profiles.of("cloud"))) {
            return;
        }
        List<String> missing = REQUIRED.stream().filter(name -> blank(environment.getProperty(name))).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("The 'cloud' profile requires these settings, which are missing or empty: "
                    + String.join(", ", missing) + ". There are no defaults on purpose; see README (cloud setup).");
        }
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
