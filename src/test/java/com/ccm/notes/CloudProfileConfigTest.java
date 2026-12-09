package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.PropertyPlaceholderHelper;

// Checks application-cloud.properties without needing any database.
class CloudProfileConfigTest {

    private static final PropertyPlaceholderHelper HELPER = new PropertyPlaceholderHelper("${", "}", ":", null, false);

    private Properties cloud() throws IOException {
        return PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-cloud.properties"));
    }

    private String resolve(String value, Map<String, String> env) {
        return HELPER.replacePlaceholders(value, env::get);
    }

    @Test
    void refusesToStartWithoutExplicitDatabaseSettings() throws IOException {
        Properties p = cloud();
        for (String key : new String[] {"spring.datasource.url", "spring.datasource.username", "spring.datasource.password"}) {
            assertThatThrownBy(() -> resolve(p.getProperty(key), Map.of()))
                    .as(key + " must have no silent default")
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void buildsCloudSqlConnectorUrlFromEnvironment() throws IOException {
        Map<String, String> env = Map.of("DB_NAME", "notes_db", "INSTANCE_CONNECTION_NAME", "proj:region:inst",
                "DB_USERNAME", "app_user", "DB_PASSWORD", "x");
        String url = resolve(cloud().getProperty("spring.datasource.url"), env);
        assertThat(url).startsWith("jdbc:postgresql:///notes_db?")
                .contains("cloudSqlInstance=proj:region:inst")
                .contains("socketFactory=com.google.cloud.sql.postgres.SocketFactory")
                .contains("ipTypes=PUBLIC")
                .contains("connectTimeout=")
                .doesNotContain("localhost");
        assertThat(resolve(cloud().getProperty("spring.datasource.username"), env)).isEqualTo("app_user");
    }

    @Test
    void cloudProfileIsSecureAndQuiet() throws IOException {
        Properties p = cloud();
        assertThat(p.getProperty("spring.jpa.show-sql")).isEqualTo("false");
        assertThat(p.getProperty("app.cookies.secure")).isEqualTo("true");
        assertThat(p.getProperty("logging.structured.format.console")).isEqualTo("com.ccm.notes.GcpLogFormatter");
    }

    @Test
    void commonSettingsKeepPortAndSafeSchemaHandling() throws IOException {
        Properties p = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        assertThat(p.getProperty("server.port")).isEqualTo("${PORT:8080}");
        assertThat(p.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(p.getProperty("spring.flyway.baseline-on-migrate")).isEqualTo("false");
        assertThat(p.getProperty("app.flyway.migrate-on-startup")).isEqualTo("${APP_MIGRATE_ON_STARTUP:false}");
        assertThat(p.getProperty("spring.datasource.hikari.maximum-pool-size")).contains("5");
    }
}
