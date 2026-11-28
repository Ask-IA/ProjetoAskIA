package com.aski.IA.dto;

import java.util.List;

/**
 * Questão real do ENEM no formato que o Quiz já usa (QuestaoGeradaDTO: `correta` é o ÍNDICE da
 * alternativa certa), mais o que é próprio da prova: de onde veio e qual página do PDF mostrar
 * quando a questão tem gráfico, figura ou tabela (`imagemUrl`).
 */
public record QuestaoEnemQuizDTO(String enunciado, List<String> alternativas, int correta, String explicacao,
                                 String fonte, String imagemUrl, boolean dependeImagem) {
}
