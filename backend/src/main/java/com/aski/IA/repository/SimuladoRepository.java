package com.aski.IA.repository;

import com.aski.IA.model.SimuladoModel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SimuladoRepository extends JpaRepository<SimuladoModel, Long> {

    /** Simulado em andamento do aluno (no máximo um: começar outro abandona o anterior). */
    Optional<SimuladoModel> findFirstByUsuarioIdAndStatusOrderByIniciadoEmDesc(Long usuarioId, String status);

    List<SimuladoModel> findByUsuarioIdAndStatus(Long usuarioId, String status);

    /** Simulados entregues, mais recente primeiro — histórico e métricas do Progresso. */
    List<SimuladoModel> findByUsuarioIdAndStatusOrderByEntregueEmDesc(Long usuarioId, String status);

    boolean existsByProvaId(Long provaId);
}
