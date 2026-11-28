package com.aski.IA.exception;

/**
 * O pedido faz sentido, mas bate com algo que já existe → 409. Ex.: a mesma prova (mesmo PDF)
 * já foi enviada; a prova já tem gabarito oficial; excluir uma prova que já tem simulados.
 */
public class ConflitoException extends RuntimeException {

    public ConflitoException(String message) {
        super(message);
    }
}
