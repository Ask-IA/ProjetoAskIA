package com.aski.IA.dto;

import java.util.List;

/** Contrato JSON da IA ao dizer de que matéria é cada questão (ver IaService.classificarMaterias). */
public record MateriasClassificadasDTO(List<ItemDTO> itens) {

    public record ItemDTO(Integer id, String materia) {
    }
}
