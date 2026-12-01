package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.aski.IA.service.EstruturaEnem.Dia;

class EstruturaEnemTest {

    @Test
    void formatoAtual() {
        assertEquals("linguagens", EstruturaEnem.area(2023, 1));
        assertEquals("humanas", EstruturaEnem.area(2023, 46));
        assertEquals("natureza", EstruturaEnem.area(2023, 135));
        assertEquals("matematica", EstruturaEnem.area(2023, 136));
        assertTrue(EstruturaEnem.ehLinguaEstrangeira(2023, Dia.HUMANAS, 5));
        assertFalse(EstruturaEnem.ehLinguaEstrangeira(2023, Dia.HUMANAS, 6));
        assertEquals(330 * 60, EstruturaEnem.duracaoOficialSegundos(2023, Dia.HUMANAS));
    }

    @Test
    void formatoAte2016() {
        assertEquals("humanas", EstruturaEnem.area(2015, 1));
        assertEquals("natureza", EstruturaEnem.area(2015, 60));
        assertEquals("linguagens", EstruturaEnem.area(2015, 91));
        assertTrue(EstruturaEnem.ehLinguaEstrangeira(2015, Dia.EXATAS, 95));
        assertFalse(EstruturaEnem.ehLinguaEstrangeira(2015, Dia.HUMANAS, 1));
    }

    @Test
    void tempoAdicional() {
        // Dia inteiro: os 60 minutos do edital do ENEM.
        assertEquals(60 * 60, EstruturaEnem.tempoAdicionalSegundos(true, 90));
        // Uma área: 40 s por questão — 45 questões = 30 min.
        assertEquals(30 * 60, EstruturaEnem.tempoAdicionalSegundos(false, 45));
        // A conta por questão bate com o dia inteiro: 90 questões = 60 min.
        assertEquals(EstruturaEnem.tempoAdicionalSegundos(true, 90), EstruturaEnem.tempoAdicionalSegundos(false, 90));
    }
}
