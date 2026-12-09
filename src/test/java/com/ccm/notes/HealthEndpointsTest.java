package com.ccm.notes;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DelegatingDataSource;

@Import(HealthEndpointsTest.BreakableDataSourceConfig.class)
class HealthEndpointsTest extends AbstractDatabaseTest {

    static final AtomicBoolean DATABASE_DOWN = new AtomicBoolean(false);

    // Wraps the real DataSource so a test can simulate "PostgreSQL is unreachable".
    @TestConfiguration
    static class BreakableDataSourceConfig {
        @Bean
        static BeanPostProcessor breakableDataSource() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof DataSource ds && !(bean instanceof DelegatingDataSource)) {
                        return new DelegatingDataSource(ds) {
                            @Override
                            public Connection getConnection() throws SQLException {
                                if (DATABASE_DOWN.get()) throw new SQLException("simulated outage");
                                return super.getConnection();
                            }

                            @Override
                            public Connection getConnection(String u, String p) throws SQLException {
                                if (DATABASE_DOWN.get()) throw new SQLException("simulated outage");
                                return super.getConnection(u, p);
                            }
                        };
                    }
                    return bean;
                }
            };
        }
    }

    @AfterEach
    void restore() {
        DATABASE_DOWN.set(false);
    }

    @Test
    void probesAreOpenAndReportUpWhenDatabaseIsHealthy() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void livenessStaysUpButReadinessGoesDownWhenDatabaseIsUnavailable() throws Exception {
        DATABASE_DOWN.set(true);
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                // no sensitive details
                .andExpect(content().string(not(containsString("simulated"))))
                .andExpect(content().string(not(containsString("jdbc"))))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void otherManagementEndpointsAreProtected() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/beans")).andExpect(status().isUnauthorized());
    }

    @Test
    void evenLoggedInUsersCannotReachUnexposedEndpoints() throws Exception {
        Session s = login();
        mvc.perform(s.apply(get("/actuator/env"))).andExpect(status().isNotFound());
        mvc.perform(s.apply(get("/actuator/heapdump"))).andExpect(status().isNotFound());
    }
}
