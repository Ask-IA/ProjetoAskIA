package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.aski.IA.dto.MetricasProgressoDTO.QuizDTO;
import com.aski.IA.dto.MetricasProgressoDTO.RedacaoDTO;
import com.aski.IA.dto.MetricasProgressoDTO.SimuladosDTO;
import com.aski.IA.service.MetricasCalculo.Redacao;
import com.aski.IA.service.MetricasCalculo.Rodada;
import com.aski.IA.service.MetricasCalculo.Simulado;

class MetricasCalculoTest {

    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 11, 28, 10, 0);

    @Test
    void quizSemRodadasNaoInventaNumero() {
        QuizDTO q = MetricasCalculo.quiz(List.of(), null);
        assertEquals(0, q.rodadas());
        assertNull(q.percentualMedio());
        assertNull(q.tempoMedioPorQuestaoSegundos());
        assertNull(q.ultima());
    }

    @Test
    void quizCalculaTempoMedioEPercentual() {
        List<Rodada> rodadas = List.of(
                new Rodada("Matemática", 10, 8, 300, "IA", AGORA),             // mais recente
                new Rodada("História", 5, 2, 150, "BANCO", AGORA.minusDays(1)),
                new Rodada("Matemática", 5, 5, 60, "ENEM", AGORA.minusDays(2)));
        QuizDTO q = MetricasCalculo.quiz(rodadas, 4.5);

        assertEquals(3, q.rodadas());
        assertEquals(20, q.questoesRespondidas());
        assertEquals(75.0, q.percentualMedio(), 0.001);       // 15 de 20
        assertEquals(170, q.tempoMedioPorRodadaSegundos());   // 510 / 3
        assertEquals(26, q.tempoMedioPorQuestaoSegundos());   // 510 / 20 = 25,5
        assertEquals(4.5, q.tendenciaPercentual(), 0.001);
        assertEquals("Matemática", q.ultima().materia());
        assertEquals("Matemática", q.porMateria().get(0).materia()); // a com mais rodadas vem primeiro
        assertEquals(2, q.porMateria().get(0).rodadas());
        assertEquals(24, q.porMateria().get(0).tempoMedioPorQuestaoSegundos()); // 360 / 15
    }

    @Test
    void redacaoMostraUltimaNotaVariacaoECompetenciaMaisFraca() {
        List<Redacao> redacoes = List.of(
                new Redacao(720, "Tema novo", AGORA, Map.of(1, 160, 2, 160, 3, 120, 4, 160, 5, 120)),
                new Redacao(600, "Tema velho", AGORA.minusDays(3), Map.of(1, 120, 2, 120, 3, 120, 4, 160, 5, 80)));
        RedacaoDTO r = MetricasCalculo.redacao(redacoes, Map.of(5, "Proposta de intervenção"));

        assertEquals(720, r.ultimaNota());
        assertEquals("Tema novo", r.ultimoTema());
        assertEquals(120, r.variacaoUltima());
        assertEquals(660, r.media());
        assertEquals(720, r.melhorNota());
        assertEquals(5, r.competenciaMaisFraca());
        assertEquals("Proposta de intervenção", r.mediaPorCompetencia().get(4).nome());
        // gráfico: da mais antiga para a mais recente
        assertEquals(600, r.ultimasNotas().get(0).nota());
        assertEquals(720, r.ultimasNotas().get(1).nota());
    }

    @Test
    void redacaoUnicaNaoTemVariacao() {
        RedacaoDTO r = MetricasCalculo.redacao(List.of(new Redacao(500, "T", AGORA, Map.of())), Map.of());
        assertNull(r.variacaoUltima());
        assertNull(r.competenciaMaisFraca());
    }

    @Test
    void simuladosSomamAreasEMarcamTempo() {
        List<Simulado> simulados = List.of(
                new Simulado(2, "ENEM 2023 · 2º dia", 30, 44, 45, 9000, 8100, false, AGORA,
                        List.of(new CorrecaoSimulado.AcertoArea("matematica", 30, 44))),
                new Simulado(1, "ENEM 2022 · 2º dia", 50, 90, 90, 16000, 18000, false, AGORA.minusDays(7),
                        List.of(new CorrecaoSimulado.AcertoArea("natureza", 20, 45),
                                new CorrecaoSimulado.AcertoArea("matematica", 30, 45))));
        SimuladosDTO s = MetricasCalculo.simulados(simulados);

        assertEquals(2, s.total());
        assertFalse(s.ultimo().dentroDoTempo()); // 9000 s > 8100 s
        assertEquals(80 * 100.0 / 134, s.percentualMedio(), 0.001);
        assertEquals(179, s.tempoMedioPorQuestaoSegundos()); // (8100 limitado + 16000) / 135
        assertNull(s.tempoMedioPorQuestaoComAdicionalSegundos()); // nenhum com tempo adicional
        assertEquals("natureza", s.porArea().get(0).area()); // ordem oficial da prova
        assertEquals(60, s.porArea().get(1).acertos());
        assertTrue(s.porArea().stream().noneMatch(a -> a.area().equals("linguagens")));
    }

    @Test
    void tempoMedioSeparaQuemTemTempoAdicional() {
        List<Simulado> simulados = List.of(
                new Simulado(2, "ENEM 2023 · Matemática", 30, 45, 45, 9900, 9900, true, AGORA, List.of()),
                new Simulado(1, "ENEM 2022 · Matemática", 30, 45, 45, 7200, 8100, false, AGORA.minusDays(1), List.of()));
        SimuladosDTO s = MetricasCalculo.simulados(simulados);

        assertEquals(160, s.tempoMedioPorQuestaoSegundos());              // 7200 / 45
        assertEquals(220, s.tempoMedioPorQuestaoComAdicionalSegundos());  // 9900 / 45
    }
}
