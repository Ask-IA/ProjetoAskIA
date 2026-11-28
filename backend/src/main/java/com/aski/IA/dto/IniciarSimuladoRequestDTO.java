package com.aski.IA.dto;

/**
 * POST /api/simulados.
 *
 * @param escopo "DIA" (a prova inteira) ou uma área: linguagens | humanas | natureza | matematica
 * @param lingua INGLES | ESPANHOL — só importa quando o simulado inclui as questões de língua
 *               estrangeira; sem informar, vale Inglês
 */
public record IniciarSimuladoRequestDTO(Long provaId, String escopo, String lingua) {
}
