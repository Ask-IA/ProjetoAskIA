package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Uma correção de redação já feita e conferida — histórico do aluno (tela "Minhas redações").
 *
 * `hashTexto`: impressão digital de tema + texto (SHA-256), usada só para IMPEDIR reenviar a
 * MESMA redação de novo em busca de uma nota melhor por sorte do modelo de IA (ver
 * RedacaoService.corrigir() e a UNIQUE (usuario_id, hash_texto) na tabela). Editar o texto —
 * mesmo uma palavra — muda o hash e libera uma correção nova, então isso nunca trava a prática
 * real: só a tentativa de "rodar a mesma redação de novo" sem mudar nada.
 */
@Entity
@Table(name = "tb_redacoes")
@Getter
@Setter
@NoArgsConstructor
public class RedacaoModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private UserModel usuario;

    @Column(nullable = false, length = 300)
    private String tema;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String texto;

    @Column(name = "hash_texto", nullable = false, length = 64)
    private String hashTexto;

    @Column(name = "nota_total", nullable = false)
    private int notaTotal;

    @Column(name = "comentario_geral", columnDefinition = "TEXT")
    private String comentarioGeral;

    @Column(name = "motivo_nota_zero", columnDefinition = "TEXT")
    private String motivoNotaZero;

    @ElementCollection
    @CollectionTable(name = "tb_redacao_competencias", joinColumns = @JoinColumn(name = "redacao_id"))
    @OrderBy("numero ASC")
    private List<CompetenciaRedacao> competencias = new ArrayList<>();

    @Column(name = "criada_em", nullable = false)
    private LocalDateTime criadaEm;

    public RedacaoModel(UserModel usuario, String tema, String texto, String hashTexto, int notaTotal,
                        String comentarioGeral, String motivoNotaZero, List<CompetenciaRedacao> competencias) {
        this.usuario = usuario;
        this.tema = tema;
        this.texto = texto;
        this.hashTexto = hashTexto;
        this.notaTotal = notaTotal;
        this.comentarioGeral = comentarioGeral;
        this.motivoNotaZero = motivoNotaZero;
        this.competencias = new ArrayList<>(competencias);
        this.criadaEm = LocalDateTime.now();
    }
}
