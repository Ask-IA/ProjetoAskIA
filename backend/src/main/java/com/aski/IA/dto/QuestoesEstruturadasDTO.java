package com.aski.IA.dto;

import java.util.List;

/**
 * Contrato JSON da IA ao ESTRUTURAR o texto bruto de questões que o ProvaTextoParser não
 * conseguiu separar sozinho (ver IaService.estruturarQuestoes). `id` é o identificador que o
 * próprio backend mandou no prompt (não o número da questão, que se repete em Inglês/Espanhol).
 */
public record QuestoesEstruturadasDTO(List<QuestaoEstruturadaDTO> questoes) {

    public record QuestaoEstruturadaDTO(Integer id, String enunciado, List<String> alternativas) {
    }
}
