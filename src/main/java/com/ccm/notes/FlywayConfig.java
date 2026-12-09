package com.ccm.notes;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Safety: by default the app NEVER changes your database schema on startup. It only validates
// that every migration has been applied, and refuses to start otherwise. Run migrations
// explicitly (./mvnw flyway:migrate, see README). APP_MIGRATE_ON_STARTUP=true is for throwaway DBs.
@Configuration
class FlywayConfig {

    @Bean
    FlywayMigrationStrategy flywayMigrationStrategy(
            @Value("${app.flyway.migrate-on-startup:false}") boolean migrateOnStartup) {
        return flyway -> {
            if (migrateOnStartup) {
                flyway.migrate();
            } else {
                flyway.validate(); // throws if migrations are pending or the history is inconsistent
            }
        };
    }
}
