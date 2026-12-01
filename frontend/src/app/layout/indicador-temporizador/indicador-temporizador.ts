// src/app/layout/indicador-temporizador/indicador-temporizador.ts
//
// Lembrete de que o temporizador de estudos continua contando fora de Matérias.
// Sem ele, o aluno sai da tela e não sabe que o tempo segue correndo.
//
// Aparece em dois lugares (o mesmo padrão do ContaAcoes):
// - modo "menu": no menu lateral, no computador;
// - modo "topo": acima do conteúdo, no celular (a barra de baixo já tem 5 destinos).
// Tocar leva de volta para Matérias, onde ficam Pausar e Encerrar.

import { Component, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TemporizadorService } from '../../services/temporizador.service';
import { Icone } from '../../shared/icone';

@Component({
  selector: 'app-indicador-temporizador',
  imports: [RouterLink, Icone],
  templateUrl: './indicador-temporizador.html',
  styleUrl: './indicador-temporizador.css',
})
export class IndicadorTemporizador {
  protected temporizador = inject(TemporizadorService);
  readonly modo = input<'menu' | 'topo'>('menu');
}
