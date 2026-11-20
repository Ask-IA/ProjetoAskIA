package com.aski.IA.dto;

import java.time.LocalDateTime;

/** Uma linha do histórico de tentativas de quiz. */
public record TentativaQuizDTO(Long id, String materiaNome, int totalQuestoes, int acertos,
                               int duracaoSegundos, String origem, LocalDateTime criadaEm) {
}
