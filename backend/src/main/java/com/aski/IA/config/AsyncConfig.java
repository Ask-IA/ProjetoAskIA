package com.aski.IA.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Liga o @Async — usado para processar as provas do ENEM enviadas em segundo plano
 * (ProvaProcessamentoService). O executor é o padrão do Spring Boot (applicationTaskExecutor).
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
