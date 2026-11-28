package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Uma prova real do ENEM enviada por um aluno (o PDF do caderno de questões de UM dia).
 * O arquivo em si fica em ProvaArquivoModel (tabela separada, para listar provas sem carregar
 * megabytes de PDF); as questões extraídas, em ProvaQuestaoModel.
 *
 * Ciclo de vida (`status`): PROCESSANDO → PRONTA ou ERRO. A extração roda em segundo plano
 * (ProvaProcessamentoService) porque um caderno de 90 questões pode levar mais que o tempo
 * máximo de uma requisição HTTP quando a IA precisa ajudar.
 */
@Entity
@Table(name = "tb_provas")
@Getter
@Setter
@NoArgsConstructor
public class ProvaModel {

    public static final String PROCESSANDO = "PROCESSANDO";
    public static final String PRONTA = "PRONTA";
    public static final String ERRO = "ERRO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private int ano;

    /** HUMANAS (1º dia) ou EXATAS (2º dia) — ver EstruturaEnem.Dia. */
    @Column(nullable = false, length = 10)
    private String dia;

    /** Ex.: "Caderno 1 - Azul". Opcional, mas o gabarito precisa ser do MESMO caderno. */
    @Column(length = 60)
    private String caderno;

    @Column(nullable = false, length = 150)
    private String fonte;

    @Column(name = "nome_arquivo", nullable = false)
    private String nomeArquivo;

    @Column(name = "hash_arquivo", nullable = false, length = 64)
    private String hashArquivo;

    @Column(name = "total_paginas", nullable = false)
    private int totalPaginas;

    @Column(nullable = false, length = 12)
    private String status;

    @Column(name = "mensagem_status", columnDefinition = "TEXT")
    private String mensagemStatus;

    @Column(name = "gabarito_texto", columnDefinition = "TEXT")
    private String gabaritoTexto;

    @Column(name = "gabarito_oficial", nullable = false)
    private boolean gabaritoOficial;

    @Column(name = "total_questoes", nullable = false)
    private int totalQuestoes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "enviado_por_usuario_id")
    private UserModel enviadoPor;

    @Column(name = "criada_em", nullable = false)
    private LocalDateTime criadaEm;

    @Column(name = "processada_em")
    private LocalDateTime processadaEm;

    /** Vezes que o processamento começou (a retomada ao subir desiste depois de 2). */
    @Column(name = "tentativas_processamento", nullable = false)
    private int tentativasProcessamento;

    /** Trava otimista: gabarito enviado durante o processamento não pisa no resultado (nem o contrário). */
    @Version
    @Column(nullable = false)
    private long versao;

    public ProvaModel(int ano, String dia, String caderno, String fonte, String nomeArquivo, String hashArquivo,
                      int totalPaginas, String gabaritoTexto, UserModel enviadoPor) {
        this.ano = ano;
        this.dia = dia;
        this.caderno = caderno;
        this.fonte = fonte;
        this.nomeArquivo = nomeArquivo;
        this.hashArquivo = hashArquivo;
        this.totalPaginas = totalPaginas;
        this.gabaritoTexto = gabaritoTexto;
        this.enviadoPor = enviadoPor;
        this.status = PROCESSANDO;
        this.criadaEm = LocalDateTime.now();
    }
}
