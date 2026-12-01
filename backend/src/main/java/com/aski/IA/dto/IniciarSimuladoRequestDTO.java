package com.aski.IA.dto;

/**
 * POST /api/simulados.
 *
 * @param escopo "DIA" (a prova inteira) ou uma área: linguagens | humanas | natureza | matematica
 * @param lingua INGLES | ESPANHOL — só importa quando o simulado inclui as questões de língua
 *               estrangeira; sem informar, vale Inglês
 * @param tempoAdicional true = o aluno tem tempo adicional no ENEM (atendimento especializado);
 *               sem informar, vale false
 */
public record IniciarSimuladoRequestDTO(Long provaId, String escopo, String lingua, Boolean tempoAdicional) {
}
