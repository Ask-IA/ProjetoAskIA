package com.aski.IA.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Resultado da correção devolvido ao frontend (também usado no histórico, GET /api/redacao/historico).
 * `notaTotal` é SEMPRE a soma calculada pelo backend (0 a 1000), nunca um número vindo da IA.
 * `id`/`criadaEm`: identificam a correção já salva — nulos só se, por algum motivo, a correção
 * não puder ser persistida (o aluno ainda vê a nota, só não entra no histórico).
 * `correcoesRestantes`: quantas correções o aluno ainda pode pedir hoje.
 */
public record CorrecaoRedacaoDTO(Long id, int notaTotal, List<CompetenciaCorrigidaDTO> competencias,
                                 String comentarioGeral, String motivoNotaZero, int correcoesRestantes,
                                 LocalDateTime criadaEm) {
}
