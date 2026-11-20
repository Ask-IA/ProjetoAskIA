package com.aski.IA.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Uma das 5 competências JÁ CONFERIDAS pelo backend (nunca o valor cru da IA). Vive dentro da
 * redação (tabela tb_redacao_competencias) — mesmo padrão de PassoResposta/tb_mensagem_passos.
 */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CompetenciaRedacao {

    @Column(nullable = false)
    private int numero;

    @Column(nullable = false, length = 60)
    private String nome;

    /** 0, 40, 80, 120, 160 ou 200 — já arredondado e zerado pelo RedacaoService. */
    @Column(nullable = false)
    private int nota;

    @Column(columnDefinition = "TEXT")
    private String comentario;

    @Column(name = "como_melhorar", columnDefinition = "TEXT")
    private String comoMelhorar;
}
