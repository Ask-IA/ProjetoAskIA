package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Um simulado: o aluno fazendo uma prova real do ENEM (o dia inteiro ou uma área só) com tempo.
 *
 * O TEMPO é medido aqui no servidor — `iniciadoEm` é gravado ao começar e `duracaoSegundos` é
 * calculado ao entregar —, e não pelo cronômetro do navegador. Assim recarregar a página,
 * trocar de aparelho ou mexer no relógio do computador não muda o tempo registrado, e o número
 * que aparece no Progresso é real.
 *
 * As questões sorteadas para o simulado (e depois as respostas) ficam em tb_simulado_questoes,
 * como coleção de valores (mesmo padrão de RedacaoModel.competencias).
 */
@Entity
@Table(name = "tb_simulados")
@Getter
@Setter
@NoArgsConstructor
public class SimuladoModel {

    public static final String EM_ANDAMENTO = "EM_ANDAMENTO";
    public static final String ENTREGUE = "ENTREGUE";
    public static final String ABANDONADO = "ABANDONADO";
    /** Escopo "a prova do dia inteira"; os outros escopos são o nome de uma área. */
    public static final String ESCOPO_DIA = "DIA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private UserModel usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prova_id", nullable = false)
    private ProvaModel prova;

    @Column(nullable = false, length = 20)
    private String escopo;

    @Column(length = 10)
    private String lingua;

    @Column(nullable = false, length = 12)
    private String status;

    @Column(name = "limite_segundos", nullable = false)
    private int limiteSegundos;

    @Column(name = "total_questoes", nullable = false)
    private int totalQuestoes;

    @Column(name = "iniciado_em", nullable = false)
    private LocalDateTime iniciadoEm;

    @Column(name = "entregue_em")
    private LocalDateTime entregueEm;

    @Column(name = "duracao_segundos")
    private Integer duracaoSegundos;

    private Integer acertos;

    private Integer validas;

    @ElementCollection
    @CollectionTable(name = "tb_simulado_questoes", joinColumns = @JoinColumn(name = "simulado_id"))
    @OrderBy("ordem ASC")
    private List<SimuladoQuestao> questoes = new ArrayList<>();

    public SimuladoModel(UserModel usuario, ProvaModel prova, String escopo, String lingua, int limiteSegundos,
                         List<SimuladoQuestao> questoes) {
        this.usuario = usuario;
        this.prova = prova;
        this.escopo = escopo;
        this.lingua = lingua;
        this.limiteSegundos = limiteSegundos;
        this.questoes = new ArrayList<>(questoes);
        this.totalQuestoes = questoes.size();
        this.status = EM_ANDAMENTO;
        this.iniciadoEm = LocalDateTime.now();
    }

    /** Segundos que ainda faltam (negativo = estourou o tempo). */
    public long restanteSegundos(LocalDateTime agora) {
        return limiteSegundos - Duration.between(iniciadoEm, agora).getSeconds();
    }
}
