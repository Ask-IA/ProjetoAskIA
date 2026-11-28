package com.aski.IA.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Corrige um simulado entregue: compara cada resposta com o gabarito OFICIAL guardado no banco
 * (nunca com algo que veio do navegador) e soma acertos no total e por área.
 *
 * Questão anulada pelo INEP ou ainda sem gabarito não conta nem como acerto nem como erro:
 * ela sai do denominador (`validas`). Sem isso, uma prova enviada sem gabarito daria 0% para
 * todo mundo, e uma questão anulada viraria erro de quem a respondeu.
 *
 * Isto NÃO é a nota TRI do ENEM — a TRI depende de parâmetros de cada questão que o INEP não
 * divulga junto com a prova. O que o app mostra é acerto bruto, e a tela diz isso.
 *
 * Classe pura, testada em CorrecaoSimuladoTest.
 */
public final class CorrecaoSimulado {

    /** O que o banco sabe de cada questão do simulado. `correta` null = sem gabarito. */
    public record QuestaoGabarito(long questaoId, int numero, String area, String correta, boolean anulada) {
    }

    /** `acertou` null = não conta (anulada ou sem gabarito). */
    public record ItemCorrigido(long questaoId, int numero, String area, String resposta, String correta,
                                boolean anulada, Boolean acertou) {
    }

    public record AcertoArea(String area, int acertos, int validas) {
    }

    public record Resultado(List<ItemCorrigido> itens, int acertos, int validas, int respondidas,
                            List<AcertoArea> porArea) {
    }

    private CorrecaoSimulado() {
    }

    public static Resultado corrigir(List<QuestaoGabarito> questoes, Map<Long, String> respostas) {
        List<ItemCorrigido> itens = new ArrayList<>(questoes.size());
        Map<String, int[]> porArea = new LinkedHashMap<>(); // área → {acertos, válidas}
        int acertos = 0;
        int validas = 0;
        int respondidas = 0;

        for (QuestaoGabarito q : questoes) {
            String resposta = normalizar(respostas == null ? null : respostas.get(q.questaoId()));
            if (resposta != null) respondidas++;

            boolean conta = !q.anulada() && q.correta() != null;
            Boolean acertou = conta ? q.correta().equals(resposta) : null;
            int[] area = porArea.computeIfAbsent(q.area(), a -> new int[2]);
            if (conta) {
                validas++;
                area[1]++;
                if (acertou) {
                    acertos++;
                    area[0]++;
                }
            }
            itens.add(new ItemCorrigido(q.questaoId(), q.numero(), q.area(), resposta, q.correta(), q.anulada(), acertou));
        }

        List<AcertoArea> areas = new ArrayList<>();
        porArea.forEach((area, n) -> areas.add(new AcertoArea(area, n[0], n[1])));
        return new Resultado(itens, acertos, validas, respondidas, areas);
    }

    /** "a", " C " → "A", "C"; qualquer outra coisa (vazio, "F", "AB") → sem resposta. */
    static String normalizar(String resposta) {
        if (resposta == null) return null;
        String r = resposta.strip().toUpperCase();
        return r.length() == 1 && r.charAt(0) >= 'A' && r.charAt(0) <= 'E' ? r : null;
    }
}
