package com.aski.IA.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Resposta de GET /api/progresso/metricas — os números REAIS de desempenho do aluno, todos
 * calculados a partir do que ele de fato fez (rodadas de quiz terminadas, redações corrigidas,
 * simulados entregues). Nenhum é estimativa: quando não há dado, o campo vem null e a tela diz
 * "ainda sem dados", em vez de mostrar zero como se fosse um resultado.
 */
public record MetricasProgressoDTO(QuizDTO quiz, RedacaoDTO redacao, SimuladosDTO simulados) {

    /**
     * @param rodadas                      rodadas de quiz terminadas (qualquer matéria)
     * @param questoesRespondidas          soma das questões de todas as rodadas
     * @param percentualMedio              acertos ÷ questões, 0 a 100 (null sem rodadas)
     * @param tendenciaPercentual          bloco recente x bloco anterior (ver EvolucaoQuizCalculo)
     * @param tempoMedioPorRodadaSegundos  média do tempo que o aluno levou para TERMINAR uma rodada
     * @param tempoMedioPorQuestaoSegundos tempo total ÷ questões respondidas
     * @param tempoTotalSegundos           tempo somado de todas as rodadas
     */
    public record QuizDTO(int rodadas, int questoesRespondidas, Double percentualMedio, Double tendenciaPercentual,
                          Integer tempoMedioPorRodadaSegundos, Integer tempoMedioPorQuestaoSegundos,
                          long tempoTotalSegundos, RodadaDTO ultima, List<QuizMateriaDTO> porMateria) {
    }

    public record RodadaDTO(String materia, int acertos, int totalQuestoes, int duracaoSegundos, String origem,
                            LocalDateTime criadaEm) {
    }

    public record QuizMateriaDTO(String materia, int rodadas, double percentualMedio,
                                 int tempoMedioPorQuestaoSegundos) {
    }

    /**
     * @param variacaoUltima      última nota menos a penúltima (null com menos de 2 redações)
     * @param ultimasNotas        até 10, da mais antiga para a mais recente (para o gráfico)
     * @param competenciaMaisFraca número (1 a 5) da competência com menor média, ou null
     */
    public record RedacaoDTO(int total, Integer ultimaNota, String ultimoTema, LocalDateTime ultimaEm,
                             Integer media, Integer melhorNota, Integer variacaoUltima, List<NotaDTO> ultimasNotas,
                             List<CompetenciaMediaDTO> mediaPorCompetencia, Integer competenciaMaisFraca) {
    }

    public record NotaDTO(int nota, LocalDateTime criadaEm) {
    }

    public record CompetenciaMediaDTO(int numero, String nome, int media) {
    }

    /**
     * @param percentualMedio              acertos ÷ questões válidas de todos os simulados entregues
     * @param tempoMedioPorQuestaoSegundos tempo real (medido no servidor) ÷ questões do simulado
     * @param porArea                      acertos somados por área do ENEM
     */
    /**
     * @param tempoMedioPorQuestaoSegundos              média dos simulados SEM tempo adicional
     * @param tempoMedioPorQuestaoComAdicionalSegundos  média dos simulados COM tempo adicional
     *                                                  (null se o aluno nunca usou)
     */
    public record SimuladosDTO(int total, SimuladoResumoDTO ultimo, Double percentualMedio,
                               Integer tempoMedioPorQuestaoSegundos, Integer tempoMedioPorQuestaoComAdicionalSegundos,
                               List<AreaDTO> porArea) {
    }

    public record SimuladoResumoDTO(long id, String prova, int acertos, int validas, int totalQuestoes,
                                    int duracaoSegundos, boolean dentroDoTempo, LocalDateTime entregueEm) {
    }

    public record AreaDTO(String area, int acertos, int validas, double percentual) {
    }
}
