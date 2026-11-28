package com.aski.IA.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Um simulado em andamento: as questões (sem gabarito) e o tempo. `restanteSegundos` é
 * calculado no servidor a partir de `iniciadoEm` — recarregar a página não zera o relógio.
 */
public record SimuladoDTO(Long id, Long provaId, String prova, String escopo, String lingua, String status,
                          LocalDateTime iniciadoEm, int limiteSegundos, long restanteSegundos,
                          List<QuestaoSimuladoDTO> questoes) {
}
