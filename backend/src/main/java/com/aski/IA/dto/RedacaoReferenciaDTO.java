package com.aski.IA.dto;

import java.time.LocalDateTime;

/** Uma redação-modelo já enviada — lista de transparência (nunca mostra quem enviou). */
public record RedacaoReferenciaDTO(Long id, String tema, int notaTotal, String fonte, Integer ano,
                                   LocalDateTime criadaEm) {
}
