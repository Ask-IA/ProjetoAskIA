package com.aski.IA.repository;

import com.aski.IA.model.ProvaQuestaoModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProvaQuestaoRepository extends JpaRepository<ProvaQuestaoModel, Long> {

    List<ProvaQuestaoModel> findByProvaIdOrderByNumeroAscLinguaEstrangeiraAsc(Long provaId);

    /** Apaga as questões antes de reprocessar uma prova (nunca sobra questão velha misturada). */
    @Modifying
    @Query("delete from ProvaQuestaoModel q where q.prova.id = :provaId")
    void apagarDaProva(@Param("provaId") Long provaId);

    /**
     * Questões que podem entrar no quiz de uma área: de prova PRONTA, com gabarito oficial e
     * não anuladas. A prova vem junto (join fetch) para montar "ENEM 2023 · questão 57".
     */
    @Query("select q from ProvaQuestaoModel q join fetch q.prova p "
            + "where q.area = :area and q.correta is not null and q.anulada = false and p.status = 'PRONTA'")
    List<ProvaQuestaoModel> validasDaArea(@Param("area") String area);

    /**
     * Resumo por prova e área (total de questões e quantas já têm gabarito), numa consulta só
     * para a lista de provas: cada linha é {provaId, area, total, comGabarito}.
     */
    @Query("select q.prova.id, q.area, count(q), sum(case when q.correta is not null then 1 else 0 end) "
            + "from ProvaQuestaoModel q group by q.prova.id, q.area")
    List<Object[]> resumoPorProvaEArea();
}
