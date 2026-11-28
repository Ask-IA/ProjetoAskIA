package com.aski.IA.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.aski.IA.exception.ConflitoException;
import com.aski.IA.exception.IaIndisponivelException;
import com.aski.IA.exception.LimiteDiarioExcedidoException;
import com.aski.IA.exception.RecursoNaoEncontradoException;
import com.aski.IA.exception.RedacaoJaCorrigidaException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.Map;

/**
 * Converte exceções em respostas JSON no formato { "message": "..." },
 * que é o que o frontend lê (err.error?.message).
 *
 * A anotação @RestControllerAdvice é o que faz o Spring realmente usar esta
 * classe. Sem ela, esta classe era ignorada e todo erro virava um 500 genérico —
 * por isso "e-mail já cadastrado" chegava no frontend como mensagem genérica.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Regra de negócio violada (e-mail duplicado, senha inválida, campo vazio...) → 400 */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
    }

    /** Cota diária de perguntas esgotada → 429 (o front mostra a tela de limite) */
    @ExceptionHandler(LimiteDiarioExcedidoException.class)
    public ResponseEntity<Map<String, String>> handleLimite(LimiteDiarioExcedidoException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("message", ex.getMessage()));
    }

    /** A chamada à OpenAI falhou ou devolveu algo incompreensível → 503 (culpa do provedor externo, não do pedido) */
    @ExceptionHandler(IaIndisponivelException.class)
    public ResponseEntity<Map<String, String>> handleIaIndisponivel(IaIndisponivelException ex) {
        log.warn("IA indisponível: {}", ex.getMessage(), ex.getCause());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", ex.getMessage()));
    }

    /**
     * Última barreira contra duplicados: duas pessoas cadastrando o mesmo nome/e-mail no
     * mesmo instante passam pela checagem do serviço, mas o índice único do banco barra. → 409
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleIntegridade(DataIntegrityViolationException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", "Esse nome ou e-mail já está em uso."));
    }

    /** A mesma redação (tema + texto) já foi corrigida antes → 409 (não é erro do pedido, é duplicidade) */
    @ExceptionHandler(RedacaoJaCorrigidaException.class)
    public ResponseEntity<Map<String, String>> handleRedacaoJaCorrigida(RedacaoJaCorrigidaException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", ex.getMessage()));
    }

    /** Já existe (mesma prova enviada de novo, gabarito já cadastrado...) → 409 */
    @ExceptionHandler(ConflitoException.class)
    public ResponseEntity<Map<String, String>> handleConflito(ConflitoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", ex.getMessage()));
    }

    /**
     * Upload maior que spring.servlet.multipart.max-file-size → 413. Sem este handler caía no
     * handler genérico (500 "Algo deu errado"), e o aluno não saberia que o problema é o tamanho.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleUploadGrande(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                .body(Map.of("message", "O arquivo passou do tamanho máximo permitido (40 MB)."));
    }

    /** Faltou o arquivo ou um campo obrigatório do formulário → 400, com o nome do que faltou. */
    @ExceptionHandler({MissingServletRequestPartException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, String>> handleFaltandoParte(Exception ex) {
        String nome = ex instanceof MissingServletRequestPartException p ? p.getRequestPartName()
                : ((MissingServletRequestParameterException) ex).getParameterName();
        return ResponseEntity.badRequest().body(Map.of("message", "Campo obrigatório não enviado: " + nome + "."));
    }

    /** Duas pessoas mexendo na mesma prova ao mesmo tempo (ex.: gabarito durante o processamento) → 409 */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, String>> handleConcorrencia(ObjectOptimisticLockingFailureException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", "Essa prova foi atualizada agora mesmo. Recarregue a página e tente de novo."));
    }

    /** Ex.: /api/provas/abc ou ano=dois-mil → 400, não 500 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> handleTipoInvalido(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "Valor inválido em: " + ex.getName() + "."));
    }

    /** Recurso inexistente ou de outro usuário → 404 */
    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public ResponseEntity<Map<String, String>> handleNaoEncontrado(RecursoNaoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", ex.getMessage()));
    }

    /**
     * Qualquer erro não previsto (ex.: NullPointerException) → 500, no MESMO formato que o
     * frontend espera, em vez do corpo cru que o Spring devolveria sozinho. O detalhe do erro
     * vai só pro log do servidor: a pessoa não precisa (nem deve) ver um stack trace.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleGenerico(Exception ex) {
        log.error("Erro não tratado", ex);
        return ResponseEntity.internalServerError()
                .body(Map.of("message", "Algo deu errado. Tente novamente em instantes."));
    }
}
