package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.aski.IA.model.MateriaModel;
import com.aski.IA.model.TopicoModel;

/** Quais tópicos entram na geração dos flashcards (RevisaoService.topicosParaRevisar). */
class RevisaoTopicosTest {

    private static MateriaModel materia(Object... nomeEConcluido) {
        MateriaModel m = new MateriaModel();
        for (int i = 0; i < nomeEConcluido.length; i += 2) {
            TopicoModel t = new TopicoModel((String) nomeEConcluido[i], m);
            t.setConcluido((Boolean) nomeEConcluido[i + 1]);
            m.getTopicos().add(t);
        }
        return m;
    }

    @Test
    void usaSoOsPendentes() {
        MateriaModel m = materia("Função afim", true, "Equação do 2º grau", false, "Porcentagem", false);
        assertEquals(List.of("Equação do 2º grau", "Porcentagem"), RevisaoService.topicosParaRevisar(m));
    }

    @Test
    void todosConcluidosVoltaAUsarTodos() {
        MateriaModel m = materia("Função afim", true, "Porcentagem", true);
        assertEquals(List.of("Função afim", "Porcentagem"), RevisaoService.topicosParaRevisar(m));
    }

    @Test
    void semTopicosDevolveListaVazia() {
        assertEquals(List.of(), RevisaoService.topicosParaRevisar(materia()));
    }
}
