package com.gameplatform.mainservice.alliance.config;

import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AllianceMigrationConfig {
    @Bean
    FlywayMigrationStrategy migrateMainAndAllianceSchemas() {
        return main -> {
            main.migrate();
            Flyway.configure()
                    .dataSource(main.getConfiguration().getDataSource())
                    .schemas("alliance")
                    .defaultSchema("alliance")
                    .locations("classpath:db/alliance-migration")
                    .load()
                    .migrate();
        };
    }
}
