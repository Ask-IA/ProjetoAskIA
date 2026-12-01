package com.aski.IA.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.aski.IA.dto.MetricasProgressoDTO.AreaDTO;
import com.aski.IA.dto.MetricasProgressoDTO.CompetenciaMediaDTO;
import com.aski.IA.dto.MetricasProgressoDTO.NotaDTO;
import com.aski.IA.dto.MetricasProgressoDTO.QuizDTO;
import com.aski.IA.dto.MetricasProgressoDTO.QuizMateriaDTO;
import com.aski.IA.dto.MetricasProgressoDTO.RedacaoDTO;
import com.aski.IA.dto.MetricasProgressoDTO.RodadaDTO;
import com.aski.IA.dto.MetricasProgressoDTO.SimuladoResumoDTO;
import com.aski.IA.dto.MetricasProgressoDTO.SimuladosDTO;

/**
 * As contas da tela de Progresso (GET /api/progresso/metricas), separadas do banco para dar
 * para testar com dados montados à mão (MetricasCalculoTest) — mesmo espírito de
 * SequenciaDeUso e EvolucaoQuizCalculo.
 *
 * Toda lista de entrada vem da MAIS RECENTE para a mais antiga (é como os repositórios
 * devolvem). Sem dado, o campo sai null — nunca zero inventado.
 */
public final class MetricasCalculo {

    /** Uma rodada de quiz terminada (cópia do que interessa de TentativaQuizModel). */
    public record Rodada(String materia, int totalQuestoes, int acertos, int duracaoSegundos, String origem,
                         LocalDateTime criadaEm) {
    }

    /** Uma redação corrigida: nota total e nota de cada competência (1 a 5). */
    public record Redacao(int nota, String tema, LocalDateTime criadaEm, Map<Integer, Integer> notasPorCompetencia) {
    }

    /** Um simulado ENTREGUE. */
    public record Simulado(long id, String prova, int acertos, int validas, int totalQuestoes, int duracaoSegundos,
                           int limiteSegundos, boolean tempoAdicional, LocalDateTime entregueEm,
                           List<CorrecaoSimulado.AcertoArea> porArea) {
    }

    private static final int NOTAS_NO_GRAFICO = 10;
    private static final List<String> ORDEM_DAS_AREAS = List.of(
            EstruturaEnem.LINGUAGENS, EstruturaEnem.HUMANAS, EstruturaEnem.NATUREZA, EstruturaEnem.MATEMATICA);

    private MetricasCalculo() {
    }

    // ---------- quiz ----------

    public static QuizDTO quiz(List<Rodada> rodadas, Double tendencia) {
        if (rodadas.isEmpty()) {
            return new QuizDTO(0, 0, null, null, null, null, 0, null, List.of());
        }
        int questoes = rodadas.stream().mapToInt(Rodada::totalQuestoes).sum();
        int acertos = rodadas.stream().mapToInt(Rodada::acertos).sum();
        long tempoTotal = rodadas.stream().mapToLong(Rodada::duracaoSegundos).sum();

        Rodada ultima = rodadas.get(0);
        RodadaDTO ultimaDTO = new RodadaDTO(ultima.materia(), ultima.acertos(), ultima.totalQuestoes(),
                ultima.duracaoSegundos(), ultima.origem(), ultima.criadaEm());

        Map<String, List<Rodada>> porMateria = new LinkedHashMap<>();
        for (Rodada r : rodadas) porMateria.computeIfAbsent(r.materia(), m -> new ArrayList<>()).add(r);
        List<QuizMateriaDTO> materias = new ArrayList<>();
        porMateria.forEach((materia, lista) -> {
            int q = lista.stream().mapToInt(Rodada::totalQuestoes).sum();
            int a = lista.stream().mapToInt(Rodada::acertos).sum();
            long t = lista.stream().mapToLong(Rodada::duracaoSegundos).sum();
            materias.add(new QuizMateriaDTO(materia, lista.size(), q == 0 ? 0 : a * 100.0 / q,
                    q == 0 ? 0 : (int) Math.round((double) t / q)));
        });
        materias.sort(Comparator.comparingInt(QuizMateriaDTO::rodadas).reversed()
                .thenComparing(QuizMateriaDTO::materia));

        return new QuizDTO(rodadas.size(), questoes,
                questoes == 0 ? null : acertos * 100.0 / questoes,
                tendencia,
                (int) Math.round((double) tempoTotal / rodadas.size()),
                questoes == 0 ? null : (int) Math.round((double) tempoTotal / questoes),
                tempoTotal, ultimaDTO, materias);
    }

    // ---------- redação ----------

    public static RedacaoDTO redacao(List<Redacao> redacoes, Map<Integer, String> nomesDasCompetencias) {
        if (redacoes.isEmpty()) {
            return new RedacaoDTO(0, null, null, null, null, null, null, List.of(), List.of(), null);
        }
        Redacao ultima = redacoes.get(0);
        int media = (int) Math.round(redacoes.stream().mapToInt(Redacao::nota).average().orElse(0));
        int melhor = redacoes.stream().mapToInt(Redacao::nota).max().orElse(0);
        Integer variacao = redacoes.size() >= 2 ? ultima.nota() - redacoes.get(1).nota() : null;

        List<NotaDTO> grafico = new ArrayList<>();
        for (int i = Math.min(NOTAS_NO_GRAFICO, redacoes.size()) - 1; i >= 0; i--) {
            grafico.add(new NotaDTO(redacoes.get(i).nota(), redacoes.get(i).criadaEm()));
        }

        List<CompetenciaMediaDTO> competencias = new ArrayList<>();
        Integer maisFraca = null;
        int menorMedia = Integer.MAX_VALUE;
        for (int numero = 1; numero <= 5; numero++) {
            final int n = numero;
            var notas = redacoes.stream()
                    .map(r -> r.notasPorCompetencia() == null ? null : r.notasPorCompetencia().get(n))
                    .filter(v -> v != null)
                    .mapToInt(Integer::intValue)
                    .toArray();
            if (notas.length == 0) continue;
            int mediaCompetencia = (int) Math.round(java.util.Arrays.stream(notas).average().orElse(0));
            competencias.add(new CompetenciaMediaDTO(numero, nomesDasCompetencias.getOrDefault(numero, "Competência " + numero),
                    mediaCompetencia));
            if (mediaCompetencia < menorMedia) {
                menorMedia = mediaCompetencia;
                maisFraca = numero;
            }
        }
        return new RedacaoDTO(redacoes.size(), ultima.nota(), ultima.tema(), ultima.criadaEm(), media, melhor, variacao,
                grafico, competencias, maisFraca);
    }

    // ---------- simulados ----------

    public static SimuladosDTO simulados(List<Simulado> simulados) {
        if (simulados.isEmpty()) {
            return new SimuladosDTO(0, null, null, null, null, List.of());
        }
        Simulado u = simulados.get(0);
        SimuladoResumoDTO ultimo = new SimuladoResumoDTO(u.id(), u.prova(), u.acertos(), u.validas(), u.totalQuestoes(),
                u.duracaoSegundos(), u.duracaoSegundos() <= u.limiteSegundos(), u.entregueEm());

        int acertos = simulados.stream().mapToInt(Simulado::acertos).sum();
        int validas = simulados.stream().mapToInt(Simulado::validas).sum();

        Map<String, int[]> areas = new LinkedHashMap<>();
        for (String area : ORDEM_DAS_AREAS) areas.put(area, new int[2]);
        for (Simulado s : simulados) {
            if (s.porArea() == null) continue;
            for (CorrecaoSimulado.AcertoArea a : s.porArea()) {
                int[] soma = areas.computeIfAbsent(a.area(), k -> new int[2]);
                soma[0] += a.acertos();
                soma[1] += a.validas();
            }
        }
        List<AreaDTO> porArea = new ArrayList<>();
        areas.forEach((area, n) -> {
            if (n[1] > 0) porArea.add(new AreaDTO(area, n[0], n[1], n[0] * 100.0 / n[1]));
        });

        return new SimuladosDTO(simulados.size(), ultimo,
                validas == 0 ? null : acertos * 100.0 / validas,
                tempoMedioPorQuestao(simulados, false),
                tempoMedioPorQuestao(simulados, true),
                porArea);
    }

    /**
     * Tempo médio por questão, separado por com/sem tempo adicional: quem tem 40 s a mais por
     * questão naturalmente usa mais tempo, e misturar os dois casos faria a média não dizer nada.
     * Simulado entregue dias depois do limite distorceria a média: conta no máximo o limite.
     */
    private static Integer tempoMedioPorQuestao(List<Simulado> simulados, boolean comTempoAdicional) {
        List<Simulado> doTipo = simulados.stream().filter(s -> s.tempoAdicional() == comTempoAdicional).toList();
        int questoes = doTipo.stream().mapToInt(Simulado::totalQuestoes).sum();
        if (questoes == 0) return null;
        long tempo = doTipo.stream().mapToLong(s -> Math.min(s.duracaoSegundos(), s.limiteSegundos())).sum();
        return (int) Math.round((double) tempo / questoes);
    }
}
