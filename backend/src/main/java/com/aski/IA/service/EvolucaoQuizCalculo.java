package com.aski.IA.service;

import com.aski.IA.model.TentativaQuizModel;

import java.util.List;

/**
 * Calcula a TENDÊNCIA de desempenho no quiz a partir do histórico de tentativas, sem depender
 * de banco nem de Spring (mesmo espírito de SequenciaDeUso — fácil de testar isoladamente).
 *
 * Regra: compara a % de acerto média das 3 tentativas mais recentes com a % média das 3
 * tentativas imediatamente anteriores a essas. Com menos de 6 tentativas no total não há
 * "antes" e "depois" suficientes para um número confiável — a tendência fica null, em vez de
 * mostrar um número que mudaria completamente na tentativa seguinte.
 *
 * Isso é o que falta hoje: hoje a tela só mostra o placar da ÚLTIMA rodada (ex.: 5/10 depois de
 * 10/10 parece uma piora, mesmo que seja só uma matéria mais difícil ou uma rodada com menos
 * sorte) — comparar BLOCOS de tentativas, não uma rodada contra a outra, dá um sinal mais
 * estável de evolução real.
 */
final class EvolucaoQuizCalculo {

    private static final int TAMANHO_DO_BLOCO = 3;
    private static final int MINIMO_DE_TENTATIVAS_PARA_TENDENCIA = TAMANHO_DO_BLOCO * 2;

    private EvolucaoQuizCalculo() {
    }

    /** % de acerto média de 0 a 100, ou null se a lista estiver vazia. */
    static Double percentualMedio(List<TentativaQuizModel> tentativas) {
        if (tentativas.isEmpty()) return null;
        long totalQuestoes = tentativas.stream().mapToLong(TentativaQuizModel::getTotalQuestoes).sum();
        long totalAcertos = tentativas.stream().mapToLong(TentativaQuizModel::getAcertos).sum();
        return totalQuestoes == 0 ? null : (totalAcertos * 100.0) / totalQuestoes;
    }

    /**
     * Pontos percentuais de diferença entre o bloco recente e o bloco anterior (positivo =
     * melhorando). `tentativas` deve vir ORDENADA da mais recente para a mais antiga.
     */
    static Double tendencia(List<TentativaQuizModel> tentativasMaisRecentesPrimeiro) {
        if (tentativasMaisRecentesPrimeiro.size() < MINIMO_DE_TENTATIVAS_PARA_TENDENCIA) return null;

        List<TentativaQuizModel> recentes = tentativasMaisRecentesPrimeiro.subList(0, TAMANHO_DO_BLOCO);
        List<TentativaQuizModel> anteriores = tentativasMaisRecentesPrimeiro.subList(
                TAMANHO_DO_BLOCO, Math.min(TAMANHO_DO_BLOCO * 2, tentativasMaisRecentesPrimeiro.size()));

        Double mediaRecente = percentualMedio(recentes);
        Double mediaAnterior = percentualMedio(anteriores);
        if (mediaRecente == null || mediaAnterior == null) return null;
        return mediaRecente - mediaAnterior;
    }
}
