package com.aski.IA.repository;

import com.aski.IA.model.RedacaoModel;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RedacaoRepository extends JpaRepository<RedacaoModel, Long> {

    /** Histórico do aluno, mais recente primeiro — usado em GET /api/redacao/historico. */
    List<RedacaoModel> findByUsuarioIdOrderByCriadaEmDesc(Long usuarioId, Pageable pageable);

    /** Mesmo tema+texto (hash) que esse aluno já corrigiu antes? Bloqueia o reenvio idêntico. */
    boolean existsByUsuarioIdAndHashTexto(Long usuarioId, String hashTexto);

    long countByUsuarioId(Long usuarioId);
}
