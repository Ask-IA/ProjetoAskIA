package com.aski.IA.dto;

import java.time.LocalDateTime;

/** Uma linha do histórico de simulados (GET /api/simulados/historico). */
public record SimuladoResumoDTO(Long id, String prova, String escopo, int acertos, int validas, int totalQuestoes,
                                int duracaoSegundos, int limiteSegundos, boolean tempoAdicional,
                                LocalDateTime entregueEm) {
}
