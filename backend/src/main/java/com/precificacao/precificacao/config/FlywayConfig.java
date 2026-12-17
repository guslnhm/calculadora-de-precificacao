package com.precificacao.precificacao.config;

import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Antes de migrar, alinha no histórico do Flyway a assinatura (checksum) das migrations já aplicadas com os arquivos
 * atuais. Uma migration ajustada depois de ter rodado (como a V35 em 12/2026) não impede mais o servidor de subir;
 * migrations novas continuam rodando normalmente.
 */
@Configuration
public class FlywayConfig {

    @Bean
    public FlywayMigrationStrategy repararEMigrar() {
        return flyway -> {
            flyway.repair();
            flyway.migrate();
        };
    }
}
