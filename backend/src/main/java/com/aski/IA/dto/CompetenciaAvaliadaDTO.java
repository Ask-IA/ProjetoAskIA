package com.aski.IA.dto;

/**
 * Avaliação de UMA competência, do jeito que a IA devolve (antes de o backend conferir).
 * `numero`: 1 a 5. `nota`: 0, 40, 80, 120, 160 ou 200.
 *
 * `Integer` (não `int`) de propósito: se a IA devolver um JSON válido mas esquecer um desses
 * dois campos numa competência, ele chega como null em vez de virar 0 em silêncio — RedacaoService
 * trata null como correção incompleta (pede pra tentar de novo), em vez de mostrar ao aluno uma
 * competência zerada sem motivo nenhum.
 */
public record CompetenciaAvaliadaDTO(Integer numero, Integer nota, String comentario, String comoMelhorar) {
}
