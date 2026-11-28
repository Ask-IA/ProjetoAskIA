package com.aski.IA.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import com.aski.IA.dto.EntregarSimuladoRequestDTO;
import com.aski.IA.dto.IniciarSimuladoRequestDTO;
import com.aski.IA.dto.ResultadoSimuladoDTO;
import com.aski.IA.dto.SimuladoDTO;
import com.aski.IA.dto.SimuladoResumoDTO;
import com.aski.IA.service.SimuladoService;

/**
 * Simulado cronometrado com prova real do ENEM. O usuário vem sempre da sessão, e cada
 * simulado só é visível para quem o começou.
 */
@RestController
@RequestMapping("/api/simulados")
public class SimuladoController {

    private final SimuladoService simuladoService;

    public SimuladoController(SimuladoService simuladoService) {
        this.simuladoService = simuladoService;
    }

    /** POST /api/simulados — começa um simulado (abandona o que estiver em andamento). */
    @PostMapping
    public SimuladoDTO iniciar(@SessionAttribute("userId") Long usuarioId, @RequestBody IniciarSimuladoRequestDTO dto) {
        return simuladoService.iniciar(usuarioId, dto);
    }

    /** GET /api/simulados/em-andamento — 200 com o simulado aberto, ou 204 se não houver. */
    @GetMapping("/em-andamento")
    public ResponseEntity<SimuladoDTO> emAndamento(@SessionAttribute("userId") Long usuarioId) {
        return simuladoService.emAndamento(usuarioId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** GET /api/simulados/historico — simulados entregues, mais recente primeiro. */
    @GetMapping("/historico")
    public List<SimuladoResumoDTO> historico(@SessionAttribute("userId") Long usuarioId) {
        return simuladoService.historico(usuarioId);
    }

    /** GET /api/simulados/{id} — retoma um simulado em andamento (questões + tempo restante). */
    @GetMapping("/{id}")
    public SimuladoDTO buscar(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id) {
        return simuladoService.buscar(usuarioId, id);
    }

    /** POST /api/simulados/{id}/entregar — corrige no servidor e devolve o resultado. */
    @PostMapping("/{id}/entregar")
    public ResultadoSimuladoDTO entregar(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id,
                                         @RequestBody(required = false) EntregarSimuladoRequestDTO dto) {
        return simuladoService.entregar(usuarioId, id, dto);
    }

    /** GET /api/simulados/{id}/resultado — correção de um simulado já entregue. */
    @GetMapping("/{id}/resultado")
    public ResultadoSimuladoDTO resultado(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id) {
        return simuladoService.resultado(usuarioId, id);
    }

    /** POST /api/simulados/{id}/abandonar — desiste sem entregar (não entra nas métricas). */
    @PostMapping("/{id}/abandonar")
    public ResponseEntity<Void> abandonar(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id) {
        simuladoService.abandonar(usuarioId, id);
        return ResponseEntity.noContent().build();
    }
}
