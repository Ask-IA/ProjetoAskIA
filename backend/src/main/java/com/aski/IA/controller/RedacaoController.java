package com.aski.IA.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import com.aski.IA.dto.CorrecaoRedacaoDTO;
import com.aski.IA.dto.CorrigirRedacaoRequestDTO;
import com.aski.IA.dto.CotaDTO;
import com.aski.IA.dto.RedacaoReferenciaDTO;
import com.aski.IA.dto.RedacaoReferenciaRequestDTO;
import com.aski.IA.service.RedacaoService;

/**
 * Corretor de redação no modelo do ENEM. Fica em /api/**, então o SessaoInterceptor já barra
 * quem não está logado. Erros saem pelo GlobalExceptionHandler, no formato { "message": ... }:
 * 400 (texto curto/longo, sem tema, nota de referência inválida), 409 (mesma redação já
 * corrigida antes), 429 (correções do dia esgotadas), 503 (IA fora do ar).
 */
@RestController
@RequestMapping("/api/redacao")
public class RedacaoController {

    private final RedacaoService redacaoService;

    public RedacaoController(RedacaoService redacaoService) {
        this.redacaoService = redacaoService;
    }

    /** GET /api/redacao/cota — quantas correções o aluno ainda pode pedir hoje. */
    @GetMapping("/cota")
    public CotaDTO cota(@SessionAttribute("userId") Long usuarioId) {
        return redacaoService.cota(usuarioId);
    }

    /** POST /api/redacao/corrigir — corrige a redação nas 5 competências e devolve a nota estimada. */
    @PostMapping("/corrigir")
    public CorrecaoRedacaoDTO corrigir(@SessionAttribute("userId") Long usuarioId,
                                       @RequestBody CorrigirRedacaoRequestDTO dto) {
        return redacaoService.corrigir(usuarioId, dto);
    }

    /** GET /api/redacao/historico — últimas correções do aluno, mais recente primeiro. */
    @GetMapping("/historico")
    public List<CorrecaoRedacaoDTO> historico(@SessionAttribute("userId") Long usuarioId) {
        return redacaoService.historico(usuarioId);
    }

    /**
     * POST /api/redacao/referencias — upload de uma redação-modelo de fonte oficial (ex.: nota
     * 1000 de uma prova real do ENEM), usada para calibrar as próximas correções por IA.
     */
    @PostMapping("/referencias")
    public RedacaoReferenciaDTO enviarReferencia(@SessionAttribute("userId") Long usuarioId,
                                                 @RequestBody RedacaoReferenciaRequestDTO dto) {
        return redacaoService.enviarReferencia(usuarioId, dto);
    }

    /** GET /api/redacao/referencias — redações-modelo já enviadas (transparência; sem o texto completo). */
    @GetMapping("/referencias")
    public List<RedacaoReferenciaDTO> listarReferencias() {
        return redacaoService.listarReferencias();
    }
}
