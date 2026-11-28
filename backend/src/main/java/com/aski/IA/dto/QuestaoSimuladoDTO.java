package com.aski.IA.dto;

import java.util.List;

/**
 * Questão do simulado SEM o gabarito (o gabarito só sai na correção, depois de entregar).
 *
 * @param contaPonto false quando a questão foi anulada ou ainda não tem gabarito oficial — a
 *                   tela avisa, para o aluno não achar que errou
 * @param imagemUrl  página original do PDF (gráficos, figuras e tabelas não vêm no texto)
 */
public record QuestaoSimuladoDTO(Long id, int numero, String area, String lingua, String enunciado,
                                 List<String> alternativas, int pagina, String imagemUrl, boolean dependeImagem,
                                 boolean contaPonto) {
}
