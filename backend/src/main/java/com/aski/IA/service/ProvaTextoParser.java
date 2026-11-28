package com.aski.IA.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aski.IA.service.EstruturaEnem.Dia;

/**
 * Transforma o TEXTO de uma prova do ENEM (uma string por página, já extraída do PDF por
 * ProvaPdfLeitor) em questões: número, página, enunciado e as 5 alternativas.
 *
 * Classe pura — sem Spring, sem PDF, sem IA — para dar para testar com texto montado à mão
 * (ProvaTextoParserTest). Funciona em duas etapas:
 *
 * 1) CORTE por questão: cada questão começa numa linha "QUESTÃO 07" (é assim em todos os
 *    cadernos do INEP). Linhas de cabeçalho/rodapé de página (código de barras, "Página 12",
 *    "CH - 1º dia | Caderno 1 - AZUL") são apagadas antes, senão grudariam no meio do texto
 *    de uma questão que continua na página seguinte. Marcos de fim de seção ("Questões de 46
 *    a 90", "PROPOSTA DE REDAÇÃO") encerram a questão anterior — sem isso, a alternativa E da
 *    questão 45 levaria junto a proposta de redação inteira.
 *
 * 2) SEPARAÇÃO das alternativas: procura, DE TRÁS PARA FRENTE, a última linha que começa com
 *    "E", depois a última "D" antes dela, e assim até "A". De trás para frente porque o
 *    enunciado em português vive começando linha com "A" ("A charge critica...") — indo do
 *    fim, a última "A" antes da "B" é a alternativa, não o artigo.
 *
 * O que não der para separar com segurança volta com `completa() == false` (ou
 * `suspeita() == true`), e quem chama (ProvaProcessamentoService) manda só essas para a IA
 * estruturar. Assim a IA vira reforço, não dependência: sem chave de IA configurada, a maior
 * parte da prova ainda entra.
 */
public final class ProvaTextoParser {

    /** Uma questão como saiu do texto. `alternativas` é null quando não deu para separar. */
    public record QuestaoExtraida(int numero, String linguaEstrangeira, int pagina, String textoBruto,
                                  String enunciado, List<String> alternativas) {

        public boolean completa() {
            return enunciado != null && !enunciado.isBlank() && alternativas != null && alternativas.size() == 5;
        }

        /**
         * Separou, mas com cara de erro: alguma alternativa vazia (costuma ser alternativa em
         * imagem) ou comprida demais (costuma ser texto da questão seguinte grudado).
         */
        public boolean suspeita() {
            if (!completa()) return true;
            for (String alternativa : alternativas) {
                if (alternativa.isBlank() || alternativa.length() > TAMANHO_MAXIMO_ALTERNATIVA) return true;
            }
            return enunciado.length() < TAMANHO_MINIMO_ENUNCIADO;
        }
    }

    /** Resultado da leitura da prova inteira. */
    public record Resultado(List<QuestaoExtraida> questoes, int paginas) {
    }

    /** Alternativas do ENEM raramente passam de ~400 caracteres. */
    static final int TAMANHO_MAXIMO_ALTERNATIVA = 700;
    static final int TAMANHO_MINIMO_ENUNCIADO = 15;

    private static final Pattern CABECALHO = Pattern.compile(
            "^[ \\t]*QUEST\\s?[ÃA]O[ \\t]+0*(\\d{1,3})\\b[ \\t]*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.MULTILINE);

    /** Linha que começa com a letra de uma alternativa: "A texto", "A) texto", "A" sozinho. */
    private static final Pattern MARCA_ALTERNATIVA = Pattern.compile("^[ \\t]*([A-E])(?:[ \\t]*[\\).:\\-–][ \\t]*|[ \\t]+|$)(.*)$");

    /** Cabeçalhos e rodapés de página dos cadernos do INEP (repetidos em toda página). */
    private static final List<Pattern> LINHAS_DESCARTAVEIS = List.of(
            Pattern.compile("^\\*[A-Z0-9]{4,}\\*$"),                                       // código de barras *010175AZ3*
            Pattern.compile("(?i)p[áa]gina\\s+\\d+\\s*$"),                                   // "... - Página 12"
            Pattern.compile("(?i)^(LC|CH|CN|MT)\\s*[-–•|]\\s*\\d\\s*[ºo°]?\\s*dia\\b.*"),    // "CH - 1º dia | Caderno 1 - AZUL"
            Pattern.compile("(?i)^\\d\\s*[ºo°]\\s*dia\\b.*caderno.*"),
            Pattern.compile("(?i)^caderno\\s+\\d+\\s*[-–]\\s*\\p{L}+.*$"),
            Pattern.compile("(?i)^enem\\s*20\\d\\d$"),
            Pattern.compile("(?iu)^(LINGUAGENS,\\s*CÓDIGOS\\s+E\\s+SUAS\\s+TECNOLOGIAS|CIÊNCIAS\\s+HUMANAS\\s+E\\s+SUAS\\s+TECNOLOGIAS|"
                    + "CIÊNCIAS\\s+DA\\s+NATUREZA\\s+E\\s+SUAS\\s+TECNOLOGIAS|MATEMÁTICA\\s+E\\s+SUAS\\s+TECNOLOGIAS)\\s*$"));

    /** Marcos de fim de seção: tudo daqui para baixo NÃO é mais da questão atual. */
    private static final Pattern FIM_DE_SECAO = Pattern.compile(
            "(?iu)^\\s*(quest[õo]es\\s+de\\s+\\d+\\s+a\\s+\\d+|proposta\\s+de\\s+reda[çc][ãa]o|instru[çc][õo]es\\s+para\\s+a\\s+reda[çc][ãa]o|"
                    + "rascunho\\s+da\\s+reda[çc][ãa]o|texto\\s+definitivo|folha\\s+de\\s+rascunho)\\b.*");

    private ProvaTextoParser() {
    }

    /**
     * @param paginas texto de cada página, na ordem (índice 0 = página 1)
     * @param ano     ano da prova — decide quais números são de língua estrangeira
     * @param dia     1º (HUMANAS) ou 2º (EXATAS) dia — números fora do dia são ignorados
     */
    public static Resultado ler(List<String> paginas, int ano, Dia dia) {
        StringBuilder texto = new StringBuilder();
        List<Integer> inicioDaPagina = new ArrayList<>();
        for (String pagina : paginas) {
            inicioDaPagina.add(texto.length());
            texto.append(limparPagina(pagina == null ? "" : pagina)).append('\n');
        }
        String completo = texto.toString();

        // 1) Acha os cabeçalhos válidos "QUESTÃO N", na ordem em que aparecem.
        record Cabecalho(int numero, String lingua, int inicioDoTexto, int posicao) {
        }
        List<Cabecalho> cabecalhos = new ArrayList<>();
        Set<Integer> vistos = new HashSet<>();
        Map<Integer, Integer> vezesLingua = new HashMap<>();
        Matcher m = CABECALHO.matcher(completo);
        while (m.find()) {
            int numero = Integer.parseInt(m.group(1));
            if (!EstruturaEnem.pertenceAoDia(dia, numero)) continue;

            String lingua = null;
            if (EstruturaEnem.ehLinguaEstrangeira(ano, dia, numero)) {
                // O caderno traz as 5 de Inglês e depois as 5 de Espanhol, com os mesmos números.
                int vez = vezesLingua.merge(numero, 1, Integer::sum);
                if (vez > 2) continue;
                lingua = vez == 1 ? EstruturaEnem.INGLES : EstruturaEnem.ESPANHOL;
            } else if (!vistos.add(numero)) {
                continue; // número repetido fora da língua estrangeira: fica a primeira ocorrência
            }
            cabecalhos.add(new Cabecalho(numero, lingua, m.end(), m.start()));
        }

        // 2) O texto de cada questão vai do fim do seu cabeçalho até o início do próximo.
        List<QuestaoExtraida> questoes = new ArrayList<>();
        for (int i = 0; i < cabecalhos.size(); i++) {
            Cabecalho c = cabecalhos.get(i);
            int fim = i + 1 < cabecalhos.size() ? cabecalhos.get(i + 1).posicao() : completo.length();
            String bruto = cortarNoFimDeSecao(completo.substring(c.inicioDoTexto(), fim)).strip();
            int pagina = paginaDa(c.posicao(), inicioDaPagina);
            questoes.add(separarAlternativas(c.numero(), c.lingua(), pagina, bruto));
        }
        return new Resultado(questoes, paginas.size());
    }

    /** Separa enunciado e alternativas A–E de um trecho já cortado (ver comentário da classe). */
    static QuestaoExtraida separarAlternativas(int numero, String lingua, int pagina, String bruto) {
        String[] linhas = bruto.split("\\R");
        int[] posicaoDaLetra = new int[5];
        int limite = linhas.length;
        for (int letra = 4; letra >= 0; letra--) {
            posicaoDaLetra[letra] = -1;
            for (int i = limite - 1; i >= 0; i--) {
                Matcher marca = MARCA_ALTERNATIVA.matcher(linhas[i]);
                if (marca.matches() && marca.group(1).charAt(0) == 'A' + letra) {
                    posicaoDaLetra[letra] = i;
                    break;
                }
            }
            if (posicaoDaLetra[letra] < 0) {
                return new QuestaoExtraida(numero, lingua, pagina, bruto, null, null);
            }
            limite = posicaoDaLetra[letra];
        }
        if (posicaoDaLetra[0] == 0) {
            // Nada antes da alternativa A: sem enunciado, não dá para confiar no corte.
            return new QuestaoExtraida(numero, lingua, pagina, bruto, null, null);
        }

        String enunciado = juntar(linhas, 0, posicaoDaLetra[0]);
        List<String> alternativas = new ArrayList<>(5);
        for (int letra = 0; letra < 5; letra++) {
            int inicio = posicaoDaLetra[letra];
            int fim = letra < 4 ? posicaoDaLetra[letra + 1] : linhas.length;
            Matcher marca = MARCA_ALTERNATIVA.matcher(linhas[inicio]);
            marca.matches();
            String primeiraLinha = marca.group(2);
            String resto = juntar(linhas, inicio + 1, fim);
            alternativas.add(juntarTrechos(primeiraLinha, resto));
        }
        return new QuestaoExtraida(numero, lingua, pagina, bruto, enunciado, alternativas);
    }

    // ---------- auxiliares ----------

    private static String limparPagina(String pagina) {
        StringBuilder limpa = new StringBuilder();
        for (String linha : pagina.split("\\R")) {
            String aparada = linha.strip();
            if (aparada.isEmpty()) {
                limpa.append('\n');
                continue;
            }
            boolean descartar = false;
            for (Pattern p : LINHAS_DESCARTAVEIS) {
                if (p.matcher(aparada).find()) {
                    descartar = true;
                    break;
                }
            }
            if (!descartar) limpa.append(aparada).append('\n');
        }
        return limpa.toString();
    }

    /** Corta o trecho na primeira linha que marca fim de seção (ver FIM_DE_SECAO). */
    private static String cortarNoFimDeSecao(String trecho) {
        int posicao = 0;
        for (String linha : trecho.split("\n", -1)) {
            if (FIM_DE_SECAO.matcher(linha).matches()) {
                return trecho.substring(0, posicao);
            }
            posicao += linha.length() + 1;
        }
        return trecho;
    }

    private static int paginaDa(int posicao, List<Integer> inicioDaPagina) {
        int pagina = 1;
        for (int i = 0; i < inicioDaPagina.size(); i++) {
            if (inicioDaPagina.get(i) <= posicao) pagina = i + 1;
            else break;
        }
        return pagina;
    }

    /** Junta linhas num parágrafo só: quebra de linha do PDF é diagramação, não sentido. */
    private static String juntar(String[] linhas, int de, int ate) {
        StringBuilder sb = new StringBuilder();
        for (int i = de; i < ate; i++) {
            String l = linhas[i].strip();
            if (l.isEmpty()) {
                if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                continue;
            }
            if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                // palavra hifenizada no fim da linha ("contex-" + "to") volta a ser uma palavra só
                if (sb.charAt(sb.length() - 1) == '-' && Character.isLowerCase(l.charAt(0))) {
                    sb.setLength(sb.length() - 1);
                } else {
                    sb.append(' ');
                }
            }
            sb.append(l);
        }
        return sb.toString().strip();
    }

    private static String juntarTrechos(String a, String b) {
        String x = a == null ? "" : a.strip();
        String y = b == null ? "" : b.strip();
        if (x.isEmpty()) return y;
        if (y.isEmpty()) return x;
        if (x.endsWith("-") && Character.isLowerCase(y.charAt(0))) {
            return x.substring(0, x.length() - 1) + y; // "conecta-" + "dos." → "conectados."
        }
        return x + " " + y;
    }
}
