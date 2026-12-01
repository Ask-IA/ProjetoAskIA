package com.aski.IA.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Correção de um simulado entregue. Acerto bruto (não é a nota TRI do ENEM — ver
 * CorrecaoSimulado). `duracaoSegundos` é o tempo real medido no servidor. `dentroDoTempo` compara
 * com `limiteSegundos`, que já inclui o tempo adicional quando o aluno o escolheu.
 */
public record ResultadoSimuladoDTO(Long id, Long provaId, String prova, String escopo, int acertos, int validas,
                                   int respondidas, int totalQuestoes, int duracaoSegundos, int limiteSegundos,
                                   boolean tempoAdicional, boolean dentroDoTempo, LocalDateTime entregueEm, List<AcertoAreaDTO> porArea,
                                   List<ItemResultadoDTO> itens) {

    public record AcertoAreaDTO(String area, int acertos, int validas) {
    }

    /** `acertou` null = não contou ponto (anulada ou sem gabarito). */
    public record ItemResultadoDTO(Long questaoId, int numero, String area, String lingua, String enunciado,
                                   List<String> alternativas, String resposta, String correta, boolean anulada,
                                   Boolean acertou, String imagemUrl) {
    }
}
