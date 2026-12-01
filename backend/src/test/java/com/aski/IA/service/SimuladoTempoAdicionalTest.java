package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aski.IA.model.ProvaModel;
import com.aski.IA.model.SimuladoModel;
import com.aski.IA.model.SimuladoQuestao;

/**
 * O tempo adicional não tem coluna própria: é deduzido comparando o limite gravado com o
 * limite padrão. Estes testes garantem que a dedução acerta nos dois escopos.
 */
class SimuladoTempoAdicionalTest {

    private static ProvaModel prova(int ano, String dia) {
        ProvaModel p = new ProvaModel();
        p.setAno(ano);
        p.setDia(dia);
        return p;
    }

    private static SimuladoModel simulado(ProvaModel prova, String escopo, int questoes, int limite) {
        List<SimuladoQuestao> itens = new ArrayList<>();
        for (int i = 0; i < questoes; i++) itens.add(new SimuladoQuestao((long) i, i, "matematica", null, null));
        return new SimuladoModel(null, prova, escopo, null, limite, itens);
    }

    @Test
    void diaInteiroSemTempoAdicional() {
        ProvaModel p = prova(2023, "EXATAS");
        int padrao = SimuladoService.limitePadrao(true, p, 90);
        assertEquals(300 * 60, padrao);
        assertFalse(SimuladoService.comTempoAdicional(simulado(p, SimuladoModel.ESCOPO_DIA, 90, padrao)));
    }

    @Test
    void diaInteiroComTempoAdicional() {
        ProvaModel p = prova(2023, "EXATAS");
        int limite = SimuladoService.limitePadrao(true, p, 90) + EstruturaEnem.tempoAdicionalSegundos(true, 90);
        assertEquals(360 * 60, limite);
        assertTrue(SimuladoService.comTempoAdicional(simulado(p, SimuladoModel.ESCOPO_DIA, 90, limite)));
    }

    @Test
    void areaComESemTempoAdicional() {
        ProvaModel p = prova(2023, "EXATAS");
        int padrao = SimuladoService.limitePadrao(false, p, 45);
        assertEquals(45 * 180, padrao);
        assertFalse(SimuladoService.comTempoAdicional(simulado(p, "matematica", 45, padrao)));

        int comAdicional = padrao + EstruturaEnem.tempoAdicionalSegundos(false, 45);
        assertEquals(45 * 220, comAdicional); // 3 min 40 s por questão
        assertTrue(SimuladoService.comTempoAdicional(simulado(p, "matematica", 45, comAdicional)));
    }
}
