package com.aski.IA.repository;

import com.aski.IA.model.TentativaQuizModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TentativaQuizRepository extends JpaRepository<TentativaQuizModel, Long> {

    /** Últimas tentativas do aluno, em QUALQUER matéria — para o resumo de gamificação. */
    List<TentativaQuizModel> findTop20ByUsuarioIdOrderByCriadaEmDesc(Long usuarioId);

    /** Últimas tentativas do aluno NUMA matéria — para a evolução mostrada na tela de Quiz. */
    List<TentativaQuizModel> findTop20ByUsuarioIdAndMateriaIdOrderByCriadaEmDesc(Long usuarioId, Long materiaId);

    long countByUsuarioId(Long usuarioId);

    /** Todas as tentativas do aluno, mais recente primeiro — métricas da tela de Progresso. */
    List<TentativaQuizModel> findByUsuarioIdOrderByCriadaEmDesc(Long usuarioId);

    @Query("select coalesce(sum(t.totalQuestoes), 0) from TentativaQuizModel t where t.usuario.id = :usuarioId")
    long somaQuestoes(@Param("usuarioId") Long usuarioId);

    @Query("select coalesce(sum(t.acertos), 0) from TentativaQuizModel t where t.usuario.id = :usuarioId")
    long somaAcertos(@Param("usuarioId") Long usuarioId);
}
