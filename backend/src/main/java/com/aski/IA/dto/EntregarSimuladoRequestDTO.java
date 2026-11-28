package com.aski.IA.dto;

import java.util.Map;

/** POST /api/simulados/{id}/entregar — id da questão → letra marcada ("A".."E"). Questão fora do mapa = em branco. */
public record EntregarSimuladoRequestDTO(Map<Long, String> respostas) {
}
