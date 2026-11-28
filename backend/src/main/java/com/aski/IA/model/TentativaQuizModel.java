package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Uma rodada de quiz TERMINADA, com acertos e tempo gasto — é o que falta hoje para a
 * gamificação enxergar EVOLUÇÃO de verdade (acertar 5/10 e depois 8/10 na mesma matéria é
 * progresso; a tela não tinha como saber disso, só o placar da última rodada).
 *
 * `materiaNome` é uma CÓPIA do nome no momento da tentativa (não só a referência à matéria):
 * se o aluno apagar a matéria depois, o histórico de evolução continua legível — só a FK
 * materia_id fica nula (ON DELETE SET NULL), o nome não se perde.
 *
 * `duracaoSegundos` vem do cronômetro do frontend (começa quando o quiz é gerado, termina
 * quando o aluno confirma a última questão) — sem isso, 10/10 em 1 minuto e 10/10 em 20
 * minutos pareciam o mesmo resultado, quando são sinais bem diferentes de domínio do assunto.
 */
@Entity
@Table(name = "tb_tentativas_quiz")
@Getter
@Setter
@NoArgsConstructor
public class TentativaQuizModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private UserModel usuario;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "materia_id")
    private MateriaModel materia;

    @Column(name = "materia_nome", nullable = false, length = 100)
    private String materiaNome;

    @Column(name = "total_questoes", nullable = false)
    private int totalQuestoes;

    @Column(nullable = false)
    private int acertos;

    @Column(name = "duracao_segundos", nullable = false)
    private int duracaoSegundos;

    /** IA | BANCO | ENEM — IA/BANCO como o "doBanco" do ResultadoGeracaoDTO; ENEM = questões de prova real. */
    @Column(nullable = false, length = 10)
    private String origem;

    @Column(name = "criada_em", nullable = false)
    private LocalDateTime criadaEm;

    public TentativaQuizModel(UserModel usuario, MateriaModel materia, String materiaNome,
                              int totalQuestoes, int acertos, int duracaoSegundos, String origem) {
        this.usuario = usuario;
        this.materia = materia;
        this.materiaNome = materiaNome;
        this.totalQuestoes = totalQuestoes;
        this.acertos = acertos;
        this.duracaoSegundos = duracaoSegundos;
        this.origem = origem;
        this.criadaEm = LocalDateTime.now();
    }
}
