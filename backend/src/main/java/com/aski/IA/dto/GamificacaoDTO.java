package com.aski.IA.dto;

/**
 * Resposta de GET /api/gamificacao.
 *
 * @param perguntasRespondidas quantas perguntas o aluno já fez ao Ask IA e recebeu resposta (no total)
 * @param diasSeguidos         dias seguidos de uso (pergunta ao Ask IA OU sessão de estudo)
 * @param usouHoje             true se já houve uso hoje (o front pode lembrar o aluno de manter a sequência)
 * @param xp                   pontos de experiência acumulados (fórmula em REGRAS_GAMIFICACAO.md)
 * @param quiz                 resumo do desempenho em quiz, em TODAS as matérias (ver QuizResumoDTO)
 */
public record GamificacaoDTO(long perguntasRespondidas, int diasSeguidos, boolean usouHoje, long xp,
                             QuizResumoDTO quiz) {

    /**
     * @param tentativas             quantas rodadas de quiz o aluno já terminou (qualquer matéria)
     * @param percentualMedio        % de acerto média de todas elas (null se ainda não fez nenhuma)
     * @param tendenciaPercentual    pontos percentuais entre as tentativas recentes e as anteriores
     *                               (positivo = melhorando); null com histórico curto — ver
     *                               EvolucaoQuizCalculo. É isto que responde "o aluno está
     *                               evoluindo?", em vez de só mostrar o placar da última rodada.
     */
    public record QuizResumoDTO(long tentativas, Double percentualMedio, Double tendenciaPercentual) {
    }
}
