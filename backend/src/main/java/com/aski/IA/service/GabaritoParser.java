package com.aski.IA.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aski.IA.service.EstruturaEnem.Dia;

/**
 * Lê o GABARITO OFICIAL de um dia do ENEM — tanto o texto do PDF que o INEP publica quanto um
 * gabarito colado à mão ("1-A 2-C 3-E...", "01 A", "1) A", um por linha ou tudo numa linha).
 *
 * Por que gabarito oficial e não a IA resolvendo a prova: o simulado e o quiz mostram "você
 * errou, a certa é a C" — se a IA errasse a resposta (e erra, sobretudo em questão com
 * gráfico ou imagem), o app ensinaria errado com cara de oficial. Sem gabarito, a questão
 * fica guardada mas não entra no quiz nem conta ponto no simulado.
 *
 * Regras:
 * - Um número do dia seguido de uma letra A–E (ou "Anulado"/"X"/"*") vira um par.
 * - Questões de língua estrangeira (1–5 no formato atual) podem vir com DUAS letras ("1 B D" =
 *   Inglês B, Espanhol D), dentro de um bloco marcado "Inglês"/"Espanhol", ou repetidas (a
 *   primeira vez é Inglês, a segunda Espanhol — a mesma ordem do caderno).
 * - Se o mesmo número aparecer duas vezes fora da língua estrangeira, vale a ÚLTIMA (o
 *   cabeçalho "Questões de 1 a 45" do PDF não pode virar "questão 1 = A").
 *
 * Classe pura, testada em GabaritoParserTest.
 */
public final class GabaritoParser {

    public static final String ANULADA = "ANULADA";

    private static final Pattern TOKEN = Pattern.compile("\\d{1,3}|\\p{L}+|\\*");
    private static final Pattern DIACRITICOS = Pattern.compile("\\p{M}");

    private GabaritoParser() {
    }

    /** Chave usada no mapa de respostas: "7", ou "3:INGLES" / "3:ESPANHOL". */
    public static String chave(int numero, String lingua) {
        return lingua == null ? String.valueOf(numero) : numero + ":" + lingua;
    }

    /**
     * @return chave(numero, lingua) → "A".."E" ou ANULADA, na ordem em que foram lidas
     */
    public static Map<String, String> ler(String texto, int ano, Dia dia) {
        Map<String, String> respostas = new LinkedHashMap<>();
        if (texto == null || texto.isBlank()) return respostas;

        String normalizado = DIACRITICOS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD))
                .replaceAll("").toUpperCase();
        List<String> tokens = new ArrayList<>();
        Matcher m = TOKEN.matcher(normalizado);
        while (m.find()) tokens.add(m.group());

        String linguaDoBloco = null;
        Map<Integer, Integer> vezesLingua = new HashMap<>();

        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (token.equals("INGLES") || token.equals("INGLESA")) { linguaDoBloco = EstruturaEnem.INGLES; continue; }
            if (token.equals("ESPANHOL") || token.equals("ESPANHOLA")) { linguaDoBloco = EstruturaEnem.ESPANHOL; continue; }
            if (!ehNumero(token)) continue;

            int numero = Integer.parseInt(token);
            if (!EstruturaEnem.pertenceAoDia(dia, numero)) continue;

            List<String> letras = new ArrayList<>(2);
            int j = i + 1;
            while (j < tokens.size() && letras.size() < 2) {
                String resposta = comoResposta(tokens.get(j));
                if (resposta == null) break;
                letras.add(resposta);
                j++;
            }
            if (letras.isEmpty()) continue;

            // "QUESTÕES DE 1 A 45": é intervalo, não resposta.
            boolean intervalo = i > 0 && tokens.get(i - 1).equals("DE") && letras.get(0).equals("A")
                    && j < tokens.size() && ehNumero(tokens.get(j));
            if (intervalo) continue;

            boolean lingua = EstruturaEnem.ehLinguaEstrangeira(ano, dia, numero);
            if (!lingua) {
                linguaDoBloco = null; // saiu do bloco de língua estrangeira
                respostas.put(chave(numero, null), letras.get(0));
            } else if (letras.size() == 2) {
                respostas.put(chave(numero, EstruturaEnem.INGLES), letras.get(0));
                respostas.put(chave(numero, EstruturaEnem.ESPANHOL), letras.get(1));
            } else if (linguaDoBloco != null) {
                respostas.put(chave(numero, linguaDoBloco), letras.get(0));
            } else {
                int vez = vezesLingua.merge(numero, 1, Integer::sum);
                if (vez <= 2) {
                    respostas.put(chave(numero, vez == 1 ? EstruturaEnem.INGLES : EstruturaEnem.ESPANHOL), letras.get(0));
                }
            }
            i = j - 1;
        }
        return respostas;
    }

    /**
     * Um gabarito real do ENEM tem as 5 letras bem distribuídas (cerca de 20% cada). "1 A 2 A 3 A..."
     * cobre todos os números mas não é gabarito — sem esta conferência, qualquer aluno poderia
     * "oficializar" respostas erradas numa prova que é de todos.
     */
    public static boolean pareceGabaritoReal(Map<String, String> respostas) {
        Map<String, Integer> porLetra = new HashMap<>();
        int validas = 0;
        for (String r : respostas.values()) {
            if (ANULADA.equals(r)) continue;
            porLetra.merge(r, 1, Integer::sum);
            validas++;
        }
        if (validas < 20) return true; // amostra pequena demais para julgar a distribuição
        int maior = porLetra.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        return porLetra.size() >= 4 && maior <= validas * 0.4;
    }

    private static boolean ehNumero(String token) {
        return !token.isEmpty() && Character.isDigit(token.charAt(0));
    }

    private static String comoResposta(String token) {
        if (token.length() == 1 && token.charAt(0) >= 'A' && token.charAt(0) <= 'E') return token;
        if (token.equals("X") || token.equals("*") || token.startsWith("ANULAD")) return ANULADA;
        return null;
    }
}
