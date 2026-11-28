package com.aski.IA.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

/**
 * O PDF original de uma prova, em tabela própria (tb_prova_arquivos): só é lido para extrair o
 * texto e para desenhar a imagem de uma página (questões com gráfico, figura ou tabela) — nunca
 * ao listar provas.
 */
@Entity
@Table(name = "tb_prova_arquivos")
@Getter
@Setter
@NoArgsConstructor
public class ProvaArquivoModel implements Persistable<Long> {

    @Id
    @Column(name = "prova_id")
    private Long provaId;

    @Column(nullable = false, columnDefinition = "bytea")
    private byte[] pdf;

    /**
     * O id é atribuído à mão (= id da prova), então o Spring Data acharia que a entidade já
     * existe e faria merge() — um SELECT a mais e uma cópia extra do PDF (até 40 MB) na memória.
     * Com isNew() verdadeiro até ser gravada/carregada, save() faz persist() direto.
     */
    @Transient
    private boolean nova = true;

    public ProvaArquivoModel(Long provaId, byte[] pdf) {
        this.provaId = provaId;
        this.pdf = pdf;
    }

    @Override
    public Long getId() {
        return provaId;
    }

    @Override
    public boolean isNew() {
        return nova;
    }

    @PostLoad
    @PostPersist
    void marcarComoGravada() {
        this.nova = false;
    }
}
