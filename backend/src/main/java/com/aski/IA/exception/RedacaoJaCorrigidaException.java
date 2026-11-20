package com.aski.IA.exception;

/**
 * O aluno tentou corrigir, de novo, exatamente o mesmo tema + texto que ele já corrigiu antes.
 * Vira 409 (Conflict) — evita que o aluno fique reenviando a mesma redação em busca de uma nota
 * melhor por sorte/variação do modelo de IA, o que destrói a credibilidade da nota mostrada.
 * Editar o texto (mesmo que uma palavra) gera um hash novo e libera uma correção nova.
 */
public class RedacaoJaCorrigidaException extends RuntimeException {
    public RedacaoJaCorrigidaException(String mensagem) {
        super(mensagem);
    }
}
