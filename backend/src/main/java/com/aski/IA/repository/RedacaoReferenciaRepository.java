package com.aski.IA.repository;

import com.aski.IA.model.RedacaoReferenciaModel;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface RedacaoReferenciaRepository extends JpaRepository<RedacaoReferenciaModel, Long> {

    /** Mais recentes primeiro — para a lista "Redações-modelo enviadas" (transparência). */
    List<RedacaoReferenciaModel> findByOrderByCriadaEmDesc(Pageable pageable);

    /**
     * Uma referência qualquer, ao acaso, para calibrar a correção de uma redação nova.
     * Nativa porque RANDOM() não existe em JPQL — é só essa uma consulta, não compensa criar
     * uma camada de abstração para evitar SQL nativo aqui.
     */
    @Query(value = "SELECT * FROM tb_redacoes_referencia ORDER BY random() LIMIT 1", nativeQuery = true)
    Optional<RedacaoReferenciaModel> escolherAleatoria();

    long count();
}
