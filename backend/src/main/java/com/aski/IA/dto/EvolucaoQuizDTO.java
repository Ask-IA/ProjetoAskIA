package com.aski.IA.dto;

import java.util.List;

/**
 * Resposta de GET/POST .../revisao/quiz/resultado|evolucao — histórico de uma matéria e a
 * tendência de desempenho, não só o placar da última rodada.
 *
 * @param tentativas             últimas tentativas nessa matéria, mais recente primeiro
 * @param percentualMedio        % de acerto média de todas elas (null se não houver nenhuma)
 * @param tendenciaPercentual    pontos percentuais entre o bloco recente e o bloco anterior de
 *                               tentativas (positivo = melhorando); null com histórico curto —
 *                               ver EvolucaoQuizCalculo
 */
public record EvolucaoQuizDTO(List<TentativaQuizDTO> tentativas, Double percentualMedio,
                              Double tendenciaPercentual) {
}
