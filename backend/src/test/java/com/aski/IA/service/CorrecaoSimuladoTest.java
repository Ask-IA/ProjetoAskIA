package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.aski.IA.service.CorrecaoSimulado.QuestaoGabarito;
import com.aski.IA.service.CorrecaoSimulado.Resultado;

class CorrecaoSimuladoTest {

    private static final List<QuestaoGabarito> QUESTOES = List.of(
            new QuestaoGabarito(1, 91, "natureza", "A", false),
            new QuestaoGabarito(2, 92, "natureza", "B", false),
            new QuestaoGabarito(3, 93, "natureza", "C", true),   // anulada
            new QuestaoGabarito(4, 136, "matematica", null, false), // sem gabarito
            new QuestaoGabarito(5, 137, "matematica", "E", false));

    @Test
    void contaAcertosEIgnoraAnuladaESemGabarito() {
        Map<Long, String> respostas = new HashMap<>();
        respostas.put(1L, "a");   // certo (minúscula vale)
        respostas.put(2L, "C");   // errado
        respostas.put(3L, "C");   // anulada: não conta
        respostas.put(4L, "D");   // sem gabarito: não conta
        respostas.put(5L, " E "); // certo
        Resultado r = CorrecaoSimulado.corrigir(QUESTOES, respostas);

        assertEquals(2, r.acertos());
        assertEquals(3, r.validas());
        assertEquals(5, r.respondidas());
        assertNull(r.itens().get(2).acertou());
        assertNull(r.itens().get(3).acertou());
    }

    @Test
    void somaPorArea() {
        Resultado r = CorrecaoSimulado.corrigir(QUESTOES, Map.of(1L, "A", 5L, "E"));
        assertEquals("natureza", r.porArea().get(0).area());
        assertEquals(1, r.porArea().get(0).acertos());
        assertEquals(2, r.porArea().get(0).validas());
        assertEquals(1, r.porArea().get(1).acertos());
        assertEquals(1, r.porArea().get(1).validas());
    }

    @Test
    void respostaInvalidaContaComoEmBranco() {
        Resultado r = CorrecaoSimulado.corrigir(QUESTOES, Map.of(1L, "F", 2L, "AB"));
        assertEquals(0, r.respondidas());
        assertEquals(0, r.acertos());
    }
}
