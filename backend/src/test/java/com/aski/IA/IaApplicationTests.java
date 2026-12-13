package com.aski.IA;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

// CORREÇÃO (auditoria de QA de 13/12/2026): sem @ActiveProfiles("test"), este teste
// exigia um Postgres de verdade rodando em localhost:5432 — "mvn test" falhava em
// qualquer ambiente sem banco no ar. Perfil "test" usa H2 em memória (ver
// application-test.properties).
@SpringBootTest
@ActiveProfiles("test")
class IaApplicationTests {

	@Test
	void contextLoads() {
	}

}
