package com.aski.IA.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Uma prova enviada, como aparece na lista (GET /api/provas) e no acompanhamento do
 * processamento (GET /api/provas/{id}). Nunca inclui o PDF nem o texto das questões.
 *
 * @param status        PROCESSANDO | PRONTA | ERRO
 * @param mensagemStatus o que aconteceu no processamento, em português (ex.: "92 questões ·
 *                      gabarito oficial aplicado em 90"), ou o motivo do erro
 * @param enviadaPorMim true quando o usuário logado foi quem enviou (só ele pode excluir)
 */
public record ProvaDTO(Long id, int ano, String dia, String caderno, String fonte, String nomeArquivo,
                       String status, String mensagemStatus, int totalPaginas, int totalQuestoes,
                       int questoesComGabarito, boolean gabaritoOficial, List<AreaDaProvaDTO> areas,
                       boolean enviadaPorMim, LocalDateTime criadaEm, LocalDateTime processadaEm) {

    /** Quantas questões de cada área a prova tem (e quantas já valem ponto). */
    public record AreaDaProvaDTO(String area, int questoes, int comGabarito) {
    }
}
