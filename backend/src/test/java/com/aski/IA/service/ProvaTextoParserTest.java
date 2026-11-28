package com.aski.IA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.aski.IA.service.EstruturaEnem.Dia;
import com.aski.IA.service.ProvaTextoParser.QuestaoExtraida;

/** Texto no formato dos cadernos do INEP, montado à mão. Não precisa de PDF nem de Spring. */
class ProvaTextoParserTest {

    private static final String PAGINA_1 = """
            *010175AZ2*
            LINGUAGENS, CÓDIGOS E SUAS TECNOLOGIAS
            Questões de 01 a 45
            QUESTÃO 01
            The sign at the entrance of the park says that dogs must be kept on a leash.
            The purpose of the sign is to
            A inform visitors about opening hours.
            B regulate the behavior of dog owners.
            C advertise a pet shop nearby.
            D warn about dangerous animals.
            E forbid people from entering.
            LC - 1º dia | Caderno 1 - AZUL - Página 2
            """;

    private static final String PAGINA_2 = """
            *010175AZ3*
            QUESTÃO 01
            El cartel informa que el museo cierra los lunes.
            A finalidad del texto es
            A anunciar una exposición.
            B informar el horario de funcionamiento.
            C vender entradas.
            D criticar a los visitantes.
            E describir una obra.
            QUESTÃO 06
            A charge critica o uso excessivo de celulares em sala de aula, sugerindo que
            a tecnologia, quando mal utilizada, prejudica a aprendizagem.
            A partir da leitura, conclui-se que o autor
            A defende a proibição total da tecnologia.
            B ironiza a dependência dos alunos em relação ao celular.
            C elogia o desempenho dos estudantes conecta-
            dos.
            D propõe o uso de tablets no lugar dos celulares.
            E ignora o papel da escola.
            LC - 1º dia | Caderno 1 - AZUL - Página 3
            """;

    private static final String PAGINA_3 = """
            *010175AZ4*
            QUESTÃO 45
            Texto sem alternativas legíveis porque elas eram imagens.
            PROPOSTA DE REDAÇÃO
            A partir da leitura dos textos motivadores, redija um texto dissertativo-argumentativo.
            E assim por diante.
            CIÊNCIAS HUMANAS E SUAS TECNOLOGIAS
            Questões de 46 a 90
            QUESTÃO 46
            Durante a Era Vargas, a criação da CLT, em 1943, consolidou direitos trabalhistas.
            Essa medida está associada à
            A) política de valorização do café.
            B) aproximação com os trabalhadores urbanos.
            C) abertura ao capital estrangeiro.
            D) reforma agrária.
            E) descentralização administrativa.
            """;

    private static List<QuestaoExtraida> ler() {
        return ProvaTextoParser.ler(List.of(PAGINA_1, PAGINA_2, PAGINA_3), 2023, Dia.HUMANAS).questoes();
    }

    @Test
    void separaCadaQuestaoPeloCabecalho() {
        List<QuestaoExtraida> q = ler();
        assertEquals(5, q.size());
        assertEquals(List.of(1, 1, 6, 45, 46), q.stream().map(QuestaoExtraida::numero).toList());
    }

    @Test
    void linguaEstrangeiraRepetidaViraInglesDepoisEspanhol() {
        List<QuestaoExtraida> q = ler();
        assertEquals(EstruturaEnem.INGLES, q.get(0).linguaEstrangeira());
        assertEquals(EstruturaEnem.ESPANHOL, q.get(1).linguaEstrangeira());
        assertNull(q.get(2).linguaEstrangeira());
    }

    @Test
    void guardaAPaginaOndeAQuestaoComeca() {
        List<QuestaoExtraida> q = ler();
        assertEquals(1, q.get(0).pagina());
        assertEquals(2, q.get(1).pagina());
        assertEquals(3, q.get(4).pagina());
    }

    @Test
    void enunciadoQueComecaComArtigoANaoViraAlternativa() {
        QuestaoExtraida q6 = ler().get(2);
        assertTrue(q6.completa());
        assertTrue(q6.enunciado().startsWith("A charge critica"));
        assertTrue(q6.enunciado().endsWith("conclui-se que o autor"));
        assertEquals("defende a proibição total da tecnologia.", q6.alternativas().get(0));
        assertEquals("ignora o papel da escola.", q6.alternativas().get(4));
    }

    @Test
    void juntaPalavraHifenizadaNaQuebraDeLinha() {
        QuestaoExtraida q6 = ler().get(2);
        assertEquals("elogia o desempenho dos estudantes conectados.", q6.alternativas().get(2));
    }

    @Test
    void rodapeECodigoDeBarrasNaoEntramNoTexto() {
        QuestaoExtraida q1 = ler().get(0);
        assertEquals("forbid people from entering.", q1.alternativas().get(4));
        assertFalse(q1.textoBruto().contains("Página"));
        assertFalse(q1.textoBruto().contains("*010175"));
    }

    @Test
    void propostaDeRedacaoNaoGrudaNaQuestaoAnterior() {
        QuestaoExtraida q45 = ler().get(3);
        assertFalse(q45.completa());
        assertFalse(q45.textoBruto().contains("dissertativo-argumentativo"));
    }

    @Test
    void aceitaLetraComParentese() {
        QuestaoExtraida q46 = ler().get(4);
        assertTrue(q46.completa());
        assertFalse(q46.suspeita());
        assertEquals("aproximação com os trabalhadores urbanos.", q46.alternativas().get(1));
    }

    @Test
    void ignoraNumerosDeOutroDia() {
        String pagina = """
                QUESTÃO 91
                Enunciado de natureza.
                A 1
                B 2
                C 3
                D 4
                E 5
                """;
        assertTrue(ProvaTextoParser.ler(List.of(pagina), 2023, Dia.HUMANAS).questoes().isEmpty());
        assertEquals(1, ProvaTextoParser.ler(List.of(pagina), 2023, Dia.EXATAS).questoes().size());
    }

    @Test
    void alternativaComLetraSozinhaNaLinha() {
        String pagina = """
                QUESTÃO 136
                Um produto custava R$ 80,00 e teve desconto de 15%. O novo preço é
                A
                R$ 68,00.
                B
                R$ 65,00.
                C
                R$ 12,00.
                D
                R$ 92,00.
                E
                R$ 70,00.
                """;
        QuestaoExtraida q = ProvaTextoParser.ler(List.of(pagina), 2023, Dia.EXATAS).questoes().get(0);
        assertTrue(q.completa());
        assertEquals("R$ 68,00.", q.alternativas().get(0));
        assertEquals("R$ 70,00.", q.alternativas().get(4));
    }

    @Test
    void alternativaGiganteMarcaComoSuspeita() {
        String longa = "texto ".repeat(200);
        String pagina = "QUESTÃO 100\nEnunciado razoavelmente longo aqui.\nA a\nB b\nC c\nD d\nE " + longa + "\n";
        QuestaoExtraida q = ProvaTextoParser.ler(List.of(pagina), 2023, Dia.EXATAS).questoes().get(0);
        assertTrue(q.completa());
        assertTrue(q.suspeita());
    }
}
