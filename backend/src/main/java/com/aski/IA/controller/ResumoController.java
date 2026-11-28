package com.aski.IA.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import com.aski.IA.dto.MetricasProgressoDTO;
import com.aski.IA.dto.ProgressoDTO;
import com.aski.IA.dto.ResumoPainelDTO;
import com.aski.IA.service.MetricasService;
import com.aski.IA.service.ResumoService;

/** Números prontos para as telas Painel e Progresso. */
@RestController
@RequestMapping("/api")
public class ResumoController {

    private final ResumoService resumoService;
    private final MetricasService metricasService;

    public ResumoController(ResumoService resumoService, MetricasService metricasService) {
        this.resumoService = resumoService;
        this.metricasService = metricasService;
    }

    @GetMapping("/painel")
    public ResumoPainelDTO painel(@SessionAttribute("userId") Long usuarioId) {
        return resumoService.painel(usuarioId);
    }

    @GetMapping("/progresso")
    public ProgressoDTO progresso(@SessionAttribute("userId") Long usuarioId) {
        return resumoService.progresso(usuarioId);
    }

    /**
     * GET /api/progresso/metricas — desempenho real: tempo no quiz, última nota da redação,
     * simulados. Endpoint à parte para a tela de Progresso não quebrar inteira se só ele falhar.
     */
    @GetMapping("/progresso/metricas")
    public MetricasProgressoDTO metricas(@SessionAttribute("userId") Long usuarioId) {
        return metricasService.metricas(usuarioId);
    }
}
