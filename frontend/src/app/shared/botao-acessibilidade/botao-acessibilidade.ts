// src/app/shared/botao-acessibilidade/botao-acessibilidade.ts
//
// Botão "Acessibilidade" que abre a gaveta do PainelAcessibilidade (no app.html).
//
// 02/12: antes era um botão flutuante, fixo na borda direita. No celular (360 px) ele
// ficava por cima de botões da tela — a lixeira de um tópico em Matérias, o "Adicionar".
// Agora ocupa um lugar próprio, no fluxo da página, e não cobre nada:
// - "menu":  no menu lateral do computador, junto do "Modo escuro";
// - "topo":  no topo do conteúdo (celular no app, e acima do cartão de login/cadastro);
// - "icone": só o ícone, no cabeçalho da landing page.

import { Component, inject, input } from '@angular/core';
import { AcessibilidadeService } from '../../core/acessibilidade.service';
import { Icone } from '../icone';

@Component({
  selector: 'app-botao-acessibilidade',
  imports: [Icone],
  template: `
    <button #botao type="button" [class]="'botao-acess ' + modo()"
            (click)="acess.alternarPainel(botao)"
            [attr.aria-expanded]="acess.painelAberto()" aria-controls="painel-acessibilidade"
            [attr.aria-label]="rotulo()" title="Acessibilidade">
      <app-icone nome="acessibilidade" [tamanho]="modo() === 'menu' ? 18 : 20" />
      @if (modo() !== 'icone') {
        <span class="texto" aria-hidden="true">Acessibilidade</span>
      }
      @if (acess.ativas()) {
        <span class="contador" aria-hidden="true">{{ acess.ativas() }}</span>
      }
    </button>
  `,
  styleUrl: './botao-acessibilidade.css',
})
export class BotaoAcessibilidade {
  protected readonly acess = inject(AcessibilidadeService);
  readonly modo = input<'menu' | 'topo' | 'icone'>('topo');

  protected rotulo(): string {
    const ativas = this.acess.ativas();
    return 'Acessibilidade' + (ativas ? `: ${ativas} ${ativas === 1 ? 'opção ligada' : 'opções ligadas'}` : '');
  }
}
