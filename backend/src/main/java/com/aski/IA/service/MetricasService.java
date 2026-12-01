package com.aski.IA.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aski.IA.dto.MetricasProgressoDTO;
import com.aski.IA.model.CompetenciaRedacao;
import com.aski.IA.model.RedacaoModel;
import com.aski.IA.model.SimuladoModel;
import com.aski.IA.repository.RedacaoRepository;
import com.aski.IA.repository.SimuladoRepository;
import com.aski.IA.repository.TentativaQuizRepository;

/**
 * Métricas reais da tela de Progresso (GET /api/progresso/metricas): tempo que o aluno leva no
 * quiz, última nota e evolução da redação, resultado dos simulados. Este serviço só busca os
 * dados; as contas ficam em MetricasCalculo (classe pura, testada sem banco).
 *
 * Fica separado do /api/progresso original (ResumoService) de propósito: se uma destas
 * consultas falhar, a tela continua mostrando ofensiva e tópicos — mesmo critério que a tela
 * já usava para a gamificação.
 */
@Service
public class MetricasService {

    /** Redações consideradas na média e no gráfico (as mais recentes). */
    private static final int REDACOES_CONSIDERADAS = 100;

    private final TentativaQuizRepository tentativaQuizRepository;
    private final RedacaoRepository redacaoRepository;
    private final SimuladoRepository simuladoRepository;
    private final GamificacaoService gamificacaoService;

    public MetricasService(TentativaQuizRepository tentativaQuizRepository, RedacaoRepository redacaoRepository,
                           SimuladoRepository simuladoRepository, GamificacaoService gamificacaoService) {
        this.tentativaQuizRepository = tentativaQuizRepository;
        this.redacaoRepository = redacaoRepository;
        this.simuladoRepository = simuladoRepository;
        this.gamificacaoService = gamificacaoService;
    }

    @Transactional(readOnly = true)
    public MetricasProgressoDTO metricas(Long usuarioId) {
        List<MetricasCalculo.Rodada> rodadas = tentativaQuizRepository.findByUsuarioIdOrderByCriadaEmDesc(usuarioId).stream()
                .map(t -> new MetricasCalculo.Rodada(t.getMateriaNome(), t.getTotalQuestoes(), t.getAcertos(),
                        t.getDuracaoSegundos(), t.getOrigem(), t.getCriadaEm()))
                .toList();
        // A tendência tem UMA definição no sistema (EvolucaoQuizCalculo, via gamificação).
        Double tendencia = gamificacaoService.resumoQuiz(usuarioId).tendenciaPercentual();

        List<RedacaoModel> redacoesSalvas = redacaoRepository.findByUsuarioIdOrderByCriadaEmDesc(usuarioId,
                PageRequest.of(0, REDACOES_CONSIDERADAS));
        Map<Integer, String> nomes = new HashMap<>();
        List<MetricasCalculo.Redacao> redacoes = redacoesSalvas.stream().map(r -> {
            Map<Integer, Integer> notas = new HashMap<>();
            for (CompetenciaRedacao c : r.getCompetencias()) {
                notas.put(c.getNumero(), c.getNota());
                nomes.putIfAbsent(c.getNumero(), c.getNome());
            }
            return new MetricasCalculo.Redacao(r.getNotaTotal(), r.getTema(), r.getCriadaEm(), notas);
        }).toList();

        List<MetricasCalculo.Simulado> simulados = simuladoRepository
                .findByUsuarioIdAndStatusOrderByEntregueEmDesc(usuarioId, SimuladoModel.ENTREGUE).stream()
                .map(s -> new MetricasCalculo.Simulado(s.getId(), SimuladoService.descrever(s),
                        s.getAcertos() == null ? 0 : s.getAcertos(), s.getValidas() == null ? 0 : s.getValidas(),
                        s.getTotalQuestoes(), s.getDuracaoSegundos() == null ? 0 : s.getDuracaoSegundos(),
                        s.getLimiteSegundos(), SimuladoService.comTempoAdicional(s), s.getEntregueEm(),
                        SimuladoService.acertosPorArea(s)))
                .toList();

        return new MetricasProgressoDTO(MetricasCalculo.quiz(rodadas, tendencia),
                MetricasCalculo.redacao(redacoes, nomes),
                MetricasCalculo.simulados(simulados));
    }
}
