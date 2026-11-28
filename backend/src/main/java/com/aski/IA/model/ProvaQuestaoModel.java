package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Uma questão extraída de uma prova real do ENEM (ProvaModel), com 5 alternativas (A–E), ao
 * contrário de tb_banco_questoes, que tem 4.
 *
 * `correta` null = ainda sem gabarito oficial: a questão existe, mas não entra no quiz nem conta
 * ponto no simulado. `pagina` permite mostrar a página original do PDF — o texto extraído perde
 * gráficos, figuras e tabelas, e `dependeImagem` diz quando isso provavelmente aconteceu.
 */
@Entity
@Table(name = "tb_prova_questoes")
@Getter
@Setter
@NoArgsConstructor
public class ProvaQuestaoModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prova_id", nullable = false)
    private ProvaModel prova;

    @Column(nullable = false)
    private int numero;

    /** INGLES | ESPANHOL nas questões de língua estrangeira; null nas demais. */
    @Column(name = "lingua_estrangeira", length = 10)
    private String linguaEstrangeira;

    @Column(nullable = false, length = 20)
    private String area;

    @Column(length = 100)
    private String materia;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String enunciado;

    @Column(name = "alternativa_a", nullable = false, columnDefinition = "TEXT")
    private String alternativaA;

    @Column(name = "alternativa_b", nullable = false, columnDefinition = "TEXT")
    private String alternativaB;

    @Column(name = "alternativa_c", nullable = false, columnDefinition = "TEXT")
    private String alternativaC;

    @Column(name = "alternativa_d", nullable = false, columnDefinition = "TEXT")
    private String alternativaD;

    @Column(name = "alternativa_e", nullable = false, columnDefinition = "TEXT")
    private String alternativaE;

    /** 'A'..'E', ou null enquanto não houver gabarito oficial. */
    @Column(length = 1)
    private String correta;

    @Column(nullable = false)
    private boolean anulada;

    @Column(nullable = false)
    private int pagina;

    @Column(name = "depende_imagem", nullable = false)
    private boolean dependeImagem;

    @Column(name = "extraida_por_ia", nullable = false)
    private boolean extraidaPorIa;

    public ProvaQuestaoModel(ProvaModel prova, int numero, String linguaEstrangeira, String area, String materia,
                             String enunciado, List<String> alternativas, int pagina, boolean dependeImagem,
                             boolean extraidaPorIa) {
        this.prova = prova;
        this.numero = numero;
        this.linguaEstrangeira = linguaEstrangeira;
        this.area = area;
        this.materia = materia;
        this.enunciado = enunciado;
        this.alternativaA = alternativas.get(0);
        this.alternativaB = alternativas.get(1);
        this.alternativaC = alternativas.get(2);
        this.alternativaD = alternativas.get(3);
        this.alternativaE = alternativas.get(4);
        this.pagina = pagina;
        this.dependeImagem = dependeImagem;
        this.extraidaPorIa = extraidaPorIa;
    }

    public List<String> alternativas() {
        return List.of(alternativaA, alternativaB, alternativaC, alternativaD, alternativaE);
    }

    /** Conta ponto no simulado / pode entrar no quiz: tem gabarito oficial e não foi anulada. */
    public boolean valida() {
        return correta != null && !anulada;
    }
}
