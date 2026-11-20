package com.aski.IA.dto;

/**
 * Upload de uma redação-modelo de fonte oficial (ex.: redação nota 1000 de uma prova real do
 * ENEM), para calibrar a correção por IA — ver RedacaoReferenciaModel.
 * As 5 notas vêm SEPARADAS (nunca um total pronto): o backend sempre soma, do mesmo jeito que
 * já faz com a nota da IA — não confia em soma vinda de fora.
 */
public record RedacaoReferenciaRequestDTO(String tema, String textoMotivador, String redacaoModelo,
                                          int notaC1, int notaC2, int notaC3, int notaC4, int notaC5,
                                          String fonte, Integer ano) {
}
