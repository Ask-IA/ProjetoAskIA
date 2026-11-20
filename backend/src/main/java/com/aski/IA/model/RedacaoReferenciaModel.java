package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Redação-modelo de fonte oficial (ex.: redação nota 1000 de uma prova real do ENEM, divulgada
 * pelo INEP ou por curso preparatório confiável), com a nota oficial de cada competência.
 *
 * Serve como ÂNCORA DE CALIBRAÇÃO: antes de corrigir a redação de um aluno, o RedacaoService
 * pega uma referência destas e manda junto no prompt — "é assim que a banca oficial pontua" —
 * para o modelo de IA ter um parâmetro real de rigor, em vez de inventar o próprio critério a
 * cada chamada (é a causa mais provável de uma mesma redação sair com notas bem diferentes em
 * tentativas diferentes). Nunca é mostrada ao aluno como se fosse a correção dele.
 *
 * `enviadoPor` é opcional e fica nulo se o usuário for removido depois (ON DELETE SET NULL) —
 * a referência continua valendo mesmo assim, ela não é "dados pessoais" de quem enviou.
 */
@Entity
@Table(name = "tb_redacoes_referencia")
@Getter
@Setter
@NoArgsConstructor
public class RedacaoReferenciaModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 300)
    private String tema;

    @Column(name = "texto_motivador", columnDefinition = "TEXT")
    private String textoMotivador;

    @Column(name = "redacao_modelo", nullable = false, columnDefinition = "TEXT")
    private String redacaoModelo;

    @Column(name = "nota_c1", nullable = false)
    private int notaC1;
    @Column(name = "nota_c2", nullable = false)
    private int notaC2;
    @Column(name = "nota_c3", nullable = false)
    private int notaC3;
    @Column(name = "nota_c4", nullable = false)
    private int notaC4;
    @Column(name = "nota_c5", nullable = false)
    private int notaC5;

    @Column(name = "nota_total", nullable = false)
    private int notaTotal;

    @Column(nullable = false, length = 150)
    private String fonte;

    private Integer ano;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "enviado_por_usuario_id")
    private UserModel enviadoPor;

    @Column(name = "criada_em", nullable = false)
    private LocalDateTime criadaEm;

    public RedacaoReferenciaModel(String tema, String textoMotivador, String redacaoModelo,
                                  int notaC1, int notaC2, int notaC3, int notaC4, int notaC5,
                                  String fonte, Integer ano, UserModel enviadoPor) {
        this.tema = tema;
        this.textoMotivador = textoMotivador;
        this.redacaoModelo = redacaoModelo;
        this.notaC1 = notaC1;
        this.notaC2 = notaC2;
        this.notaC3 = notaC3;
        this.notaC4 = notaC4;
        this.notaC5 = notaC5;
        this.notaTotal = notaC1 + notaC2 + notaC3 + notaC4 + notaC5;
        this.fonte = fonte;
        this.ano = ano;
        this.enviadoPor = enviadoPor;
        this.criadaEm = LocalDateTime.now();
    }
}
