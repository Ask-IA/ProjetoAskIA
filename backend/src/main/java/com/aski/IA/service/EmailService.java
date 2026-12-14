package com.aski.IA.service;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Envia e-mails transacionais via API HTTP da Resend (https://resend.com/docs/api-reference/emails/send-email).
 *
 * Sem RESEND_API_KEY configurada no .env, o envio não acontece — só fica
 * registrado no log do servidor. O resto do fluxo de "esqueci minha senha"
 * continua funcionando normalmente: por segurança (não revelar se um e-mail
 * existe na base), PasswordResetService nunca deixa uma falha de envio
 * aparecer pro aluno como erro.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final RestClient restClient;
    private final String remetente;
    private final boolean configurado;

    public EmailService(@Value("${app.resend.api-key}") String apiKey,
                        @Value("${app.resend.remetente}") String remetente) {
        this.remetente = remetente;
        this.configurado = apiKey != null && !apiKey.isBlank();
        this.restClient = RestClient.builder()
                .baseUrl("https://api.resend.com")
                .defaultHeader("Authorization", "Bearer " + (apiKey == null ? "" : apiKey))
                .build();
    }

    public void enviarRedefinicaoSenha(String destinatario, String nomeDoAluno, String link) {
        if (!configurado) {
            log.warn("RESEND_API_KEY não configurada: e-mail de redefinição de senha NÃO foi enviado para {}", destinatario);
            return;
        }

        String primeiroNome = (nomeDoAluno == null || nomeDoAluno.isBlank())
                ? "" : nomeDoAluno.trim().split("\\s+")[0];

        String html = """
                <div style="background:#F4F5F7; padding: 32px 16px; font-family: 'DM Sans', Arial, sans-serif;">
                  <div style="max-width: 480px; margin: 0 auto; background:#FFFFFF; border-radius: 16px; overflow: hidden; border: 1px solid #E3E6EB;">
                    <div style="background: linear-gradient(160deg, #0D0D14, #1E1E3A); padding: 28px 32px;">
                      <span style="color:#FFFFFF; font-size: 22px; font-weight: 700; letter-spacing: -0.02em;">Ask.IA</span>
                    </div>
                    <div style="padding: 32px; color:#16181D;">
                      <p style="margin: 0 0 16px; font-size: 15px; color:#16181D;">Oi%s,</p>
                      <p style="margin: 0 0 24px; font-size: 15px; line-height: 1.6; color:#4A5160;">
                        Recebemos um pedido para redefinir a sua senha. Clique no botão abaixo para
                        escolher uma nova senha. Esse link vale por <strong>30 minutos</strong>.
                      </p>
                      <p style="margin: 0 0 28px; text-align: center;">
                        <a href="%s" style="background:#1D4ED8; color:#ffffff; padding:14px 28px;
                           border-radius:10px; text-decoration:none; display:inline-block;
                           font-weight: 600; font-size: 15px;">Redefinir minha senha</a>
                      </p>
                      <p style="margin: 0; color:#6B7280; font-size: 13px; line-height: 1.5;">
                        Se você não pediu isso, pode ignorar este e-mail — sua senha continua a mesma.
                      </p>
                    </div>
                  </div>
                  <p style="text-align:center; color:#9CA3AF; font-size: 12px; margin-top: 20px;">Ask.IA — assistente de estudos para o ENEM</p>
                </div>
                """.formatted(primeiroNome.isEmpty() ? "" : ", " + primeiroNome, link);

        try {
            restClient.post()
                    .uri("/emails")
                    .body(Map.of(
                            "from", remetente,
                            "to", List.of(destinatario),
                            "subject", "Redefinir sua senha no Ask.IA",
                            "html", html))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Falha ao enviar e-mail de redefinição de senha via Resend para {}: {}", destinatario, e.getMessage());
        }
    }
}
