package com.aski.IA.service;

/**
 * Como a prova do ENEM é numerada — de que área é cada questão, quais são as de língua
 * estrangeira e quanto tempo dura cada dia. Classe pura (sem Spring, sem banco), testada em
 * EstruturaEnemTest.
 *
 * A partir de 2017 (formato atual):
 *   1º dia ("Humanas" no app): Linguagens 1–45 (1–5 = Inglês OU Espanhol) + Ciências Humanas 46–90 + Redação, 5h30
 *   2º dia ("Exatas" no app):  Ciências da Natureza 91–135 + Matemática 136–180, 5h
 * Até 2016 a ordem era outra:
 *   1º dia: Ciências Humanas 1–45 + Ciências da Natureza 46–90, 4h30
 *   2º dia: Linguagens 91–135 (91–95 = língua estrangeira) + Matemática 136–180 + Redação, 5h30
 *
 * O app chama os dias de "Humanas" e "Exatas" porque é assim que o aluno pede a prova (e é o
 * formato de hoje), mas a área de CADA questão sempre sai daqui, pelo ano — então uma prova de
 * 2015 enviada como "1º dia" continua com as áreas certas.
 */
public final class EstruturaEnem {

    /** 1º dia (HUMANAS) ou 2º dia (EXATAS), no vocabulário do app. */
    public enum Dia { HUMANAS, EXATAS }

    public static final String LINGUAGENS = "linguagens";
    public static final String HUMANAS = "humanas";
    public static final String NATUREZA = "natureza";
    public static final String MATEMATICA = "matematica";

    public static final String INGLES = "INGLES";
    public static final String ESPANHOL = "ESPANHOL";

    /** Primeiro ano aceito no upload (o ENEM com 180 questões em 2 dias existe desde 2009). */
    public static final int PRIMEIRO_ANO = 2009;
    private static final int ANO_FORMATO_ATUAL = 2017;

    private EstruturaEnem() {
    }

    public static int primeiraQuestao(Dia dia) {
        return dia == Dia.HUMANAS ? 1 : 91;
    }

    public static int ultimaQuestao(Dia dia) {
        return dia == Dia.HUMANAS ? 90 : 180;
    }

    public static boolean pertenceAoDia(Dia dia, int numero) {
        return numero >= primeiraQuestao(dia) && numero <= ultimaQuestao(dia);
    }

    /** Área da questão (mesmas chaves de areas.ts no frontend e de tb_banco_questoes). */
    public static String area(int ano, int numero) {
        if (numero < 1 || numero > 180) {
            throw new IllegalArgumentException("Questão fora da prova: " + numero);
        }
        if (ano >= ANO_FORMATO_ATUAL) {
            if (numero <= 45) return LINGUAGENS;
            if (numero <= 90) return HUMANAS;
            if (numero <= 135) return NATUREZA;
            return MATEMATICA;
        }
        if (numero <= 45) return HUMANAS;
        if (numero <= 90) return NATUREZA;
        if (numero <= 135) return LINGUAGENS;
        return MATEMATICA;
    }

    /** Primeira questão de língua estrangeira (as 5 seguintes também são), ou -1 se o dia não tem. */
    public static int inicioLinguaEstrangeira(int ano, Dia dia) {
        if (ano >= ANO_FORMATO_ATUAL) return dia == Dia.HUMANAS ? 1 : -1;
        return dia == Dia.EXATAS ? 91 : -1;
    }

    public static boolean ehLinguaEstrangeira(int ano, Dia dia, int numero) {
        int inicio = inicioLinguaEstrangeira(ano, dia);
        return inicio > 0 && numero >= inicio && numero < inicio + 5;
    }

    /** Duração oficial do dia inteiro, em segundos (o 1º dia atual inclui o tempo da redação). */
    public static int duracaoOficialSegundos(int ano, Dia dia) {
        int minutos;
        if (ano >= ANO_FORMATO_ATUAL) {
            minutos = dia == Dia.HUMANAS ? 330 : 300;
        } else {
            minutos = dia == Dia.HUMANAS ? 270 : 330;
        }
        return minutos * 60;
    }

    /**
     * Tempo de um simulado de UMA área só (45 questões): 3 minutos por questão — a média do dia
     * mais apertado (2º dia atual: 180 questões em 5h, ou seja 90 em 300 min ≈ 3,3 min).
     */
    public static int duracaoPorQuestoesSegundos(int quantidade) {
        return quantidade * 180;
    }

    /** Nome legível de uma área, para mensagens e para a explicação das questões no quiz. */
    public static String nomeArea(String area) {
        return switch (area) {
            case LINGUAGENS -> "Linguagens";
            case HUMANAS -> "Ciências Humanas";
            case NATUREZA -> "Ciências da Natureza";
            case MATEMATICA -> "Matemática";
            default -> area;
        };
    }
}
