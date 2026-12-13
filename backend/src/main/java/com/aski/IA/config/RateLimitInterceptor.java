package com.aski.IA.config;

import java.time.Duration;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Freio contra força bruta em /auth/login, /auth/register e
 * /auth/esqueci-senha — os três únicos endpoints públicos que aceitam
 * tentativas repetidas de adivinhar senha, criar conta em massa, ou
 * "spammar" o e-mail de redefinição de alguém. Os demais endpoints de /auth
 * (logout, redefinir-senha, me) não precisam: ou exigem o token que já saiu
 * por e-mail, ou não fazem sentido repetir.
 *
 * Por IP (ver {@link #ipDoCliente}), não por conta — assim nem revela se a
 * conta existe (coerente com UserService/PasswordResetService, que já
 * tomam esse cuidado na mensagem de erro).
 *
 * Registrado só nesses 3 caminhos em WebConfig; não entra no SessaoInterceptor
 * porque estes 3 são justamente os endpoints onde ainda não existe sessão.
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

	private record Limite(int maxTentativas, Duration janela) {
	}

	// Login: 5 tentativas por minuto — permite errar a senha algumas vezes
	// sem travar, mas barra um script testando senha atrás de senha.
	private static final Limite LOGIN = new Limite(5, Duration.ofMinutes(1));
	// Cadastro e "esqueci minha senha" são ações raras para uma pessoa real:
	// janela mais larga e teto mais baixo.
	private static final Limite REGISTRO = new Limite(5, Duration.ofMinutes(10));
	private static final Limite ESQUECI_SENHA = new Limite(3, Duration.ofMinutes(10));

	private static final Map<String, Limite> LIMITES_POR_CAMINHO = Map.of(
			"/auth/login", LOGIN,
			"/auth/register", REGISTRO,
			"/auth/esqueci-senha", ESQUECI_SENHA);

	private final RateLimiter rateLimiter;

	public RateLimitInterceptor(RateLimiter rateLimiter) {
		this.rateLimiter = rateLimiter;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws Exception {

		Limite limite = LIMITES_POR_CAMINHO.get(request.getRequestURI());
		if (limite == null) {
			return true; // caminho sem registro aqui (não devia acontecer, ver WebConfig) — não bloqueia
		}

		String ip = ipDoCliente(request);
		boolean permitido = rateLimiter.permitir(request.getRequestURI(), ip, limite.maxTentativas(), limite.janela());

		if (!permitido) {
			response.setStatus(429); // Too Many Requests
			response.setContentType("application/json;charset=UTF-8");
			response.getWriter().write("{\"message\":\"Muitas tentativas. Aguarde um pouco e tente de novo.\"}");
			return false;
		}
		return true;
	}

	/**
	 * CORREÇÃO (auditoria de QA/segurança de 13/12/2026): a versão anterior lia
	 * o PRIMEIRO valor de X-Forwarded-For, que é escrito pelo próprio cliente e
	 * não pelo nginx — qualquer um podia mandar "X-Forwarded-For: 1.2.3.4" e
	 * burlar o limite de tentativas usando um IP diferente a cada requisição
	 * (comprovado manualmente: 7 tentativas de login com X-Forwarded-For
	 * forjado e variável passaram direto, sem nunca cair no 429).
	 *
	 * O nginx deste repositório (frontend/nginx.conf) define X-Real-IP sempre
	 * como $remote_addr (não dá pra forjar: é o IP da conexão TCP que chega
	 * nele) e X-Forwarded-For com $proxy_add_x_forwarded_for, que só
	 * ACRESCENTA ao valor que já veio do cliente — por isso, com nginx na
	 * frente, X-Forwarded-For pode ter 2+ valores e o primeiro ainda é o
	 * forjado pelo cliente. X-Real-IP é a fonte confiável aqui.
	 *
	 * Importante: isso só é seguro se o backend NÃO estiver acessível
	 * diretamente (só através do nginx) — ver correção também em
	 * docker-compose.yml, que agora publica a porta 8080 só em 127.0.0.1.
	 */
	private String ipDoCliente(HttpServletRequest request) {
		String real = request.getHeader("X-Real-IP");
		if (real != null && !real.isBlank()) {
			return real.trim();
		}
		// Fallback só para quem não usa o nginx deste repositório (ex.: load balancer próprio):
		// o ÚLTIMO salto de X-Forwarded-For é o mais próximo do servidor, logo o menos fácil de
		// forjar (o primeiro proxy de confiança da cadeia é quem o escreve por último).
		String encaminhado = request.getHeader("X-Forwarded-For");
		if (encaminhado != null && !encaminhado.isBlank()) {
			String[] saltos = encaminhado.split(",");
			return saltos[saltos.length - 1].trim();
		}
		return request.getRemoteAddr();
	}
}
