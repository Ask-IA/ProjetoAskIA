package com.aski.IA.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Uma questão dentro de um simulado (tabela tb_simulado_questoes). `questaoId` aponta para
 * tb_prova_questoes; `area` é uma cópia, para o acerto por área sair sem join.
 * `acertou` null = não contou (anulada ou sem gabarito quando o simulado foi entregue).
 */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SimuladoQuestao {

    @Column(name = "questao_id", nullable = false)
    private Long questaoId;

    @Column(nullable = false)
    private int ordem;

    @Column(nullable = false, length = 20)
    private String area;

    @Column(length = 1)
    private String resposta;

    private Boolean acertou;
}
