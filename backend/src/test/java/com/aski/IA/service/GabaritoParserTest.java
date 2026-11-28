package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.aski.IA.service.EstruturaEnem.Dia;

class GabaritoParserTest {

    @Test
    void gabaritoColadoComHifen() {
        Map<String, String> g = GabaritoParser.ler("91-A, 92-c 93 E\n94) B", 2023, Dia.EXATAS);
        assertEquals("A", g.get("91"));
        assertEquals("C", g.get("92"));
        assertEquals("E", g.get("93"));
        assertEquals("B", g.get("94"));
    }

    @Test
    void duasLetrasNaLinguaEstrangeiraSaoInglesEEspanhol() {
        Map<String, String> g = GabaritoParser.ler("QUESTÃO GABARITO INGLÊS ESPANHOL\n1 B D\n2 A A\n6 C", 2023, Dia.HUMANAS);
        assertEquals("B", g.get("1:INGLES"));
        assertEquals("D", g.get("1:ESPANHOL"));
        assertEquals("A", g.get("2:ESPANHOL"));
        assertEquals("C", g.get("6"));
    }

    @Test
    void blocosSeparadosPorLingua() {
        String texto = "Inglês 1 A 2 B 3 C 4 D 5 E Espanhol 1 E 2 D 3 C 4 B 5 A 6 C";
        Map<String, String> g = GabaritoParser.ler(texto, 2023, Dia.HUMANAS);
        assertEquals("A", g.get("1:INGLES"));
        assertEquals("E", g.get("1:ESPANHOL"));
        assertEquals("A", g.get("5:ESPANHOL"));
        assertEquals("C", g.get("6"));
    }

    @Test
    void cabecalhoDeIntervaloNaoViraResposta() {
        Map<String, String> g = GabaritoParser.ler("Questões de 46 a 90\n46 C\n47 E", 2023, Dia.HUMANAS);
        assertEquals("C", g.get("46"));
        assertEquals(2, g.size());
    }

    @Test
    void anuladaEReconhecida() {
        Map<String, String> g = GabaritoParser.ler("150 Anulado 151 X 152 D", 2023, Dia.EXATAS);
        assertEquals(GabaritoParser.ANULADA, g.get("150"));
        assertEquals(GabaritoParser.ANULADA, g.get("151"));
        assertEquals("D", g.get("152"));
    }

    @Test
    void tabelaEmDuasColunas() {
        Map<String, String> g = GabaritoParser.ler("136 A 159 C\n137 B 160 D", 2023, Dia.EXATAS);
        assertEquals("A", g.get("136"));
        assertEquals("C", g.get("159"));
        assertEquals("D", g.get("160"));
    }

    @Test
    void gabaritoComTudoNaMesmaLetraNaoPareceReal() {
        StringBuilder tudoA = new StringBuilder();
        StringBuilder real = new StringBuilder();
        for (int n = 91; n <= 180; n++) {
            tudoA.append(n).append(" A ");
            real.append(n).append(' ').append("ABCDE".charAt(n % 5)).append(' ');
        }
        assertFalse(GabaritoParser.pareceGabaritoReal(GabaritoParser.ler(tudoA.toString(), 2023, Dia.EXATAS)));
        assertTrue(GabaritoParser.pareceGabaritoReal(GabaritoParser.ler(real.toString(), 2023, Dia.EXATAS)));
    }

    @Test
    void numerosDeOutroDiaSaoIgnorados() {
        Map<String, String> g = GabaritoParser.ler("10 A 95 B", 2023, Dia.EXATAS);
        assertFalse(g.containsKey("10"));
        assertTrue(g.containsKey("95"));
    }
}
