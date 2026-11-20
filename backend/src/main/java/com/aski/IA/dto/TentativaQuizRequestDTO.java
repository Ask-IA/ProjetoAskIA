package com.aski.IA.dto;

/**
 * Pedido de POST .../revisao/quiz/resultado — registra uma rodada de quiz TERMINADA.
 * `origem`: "IA" ou "BANCO" (de onde vieram as questões respondidas, ver ResultadoGeracaoDTO).
 */
public record TentativaQuizRequestDTO(int totalQuestoes, int acertos, int duracaoSegundos, String origem) {
}
