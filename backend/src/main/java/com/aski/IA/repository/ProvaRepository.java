package com.aski.IA.repository;

import com.aski.IA.model.ProvaModel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ProvaRepository extends JpaRepository<ProvaModel, Long> {

    /** Lista pública de provas: mais recentes (por ano da prova) primeiro. */
    List<ProvaModel> findAllByOrderByAnoDescDiaAscCriadaEmDesc();

    Optional<ProvaModel> findByHashArquivo(String hashArquivo);

    /** Provas que ficaram no meio do processamento (ex.: o backend reiniciou) — retomadas ao subir. */
    List<ProvaModel> findByStatus(String status);

    /** Quantas provas o usuário já enviou desde um instante — limite diário de upload. */
    long countByEnviadoPorIdAndCriadaEmAfter(Long usuarioId, LocalDateTime desde);
}
