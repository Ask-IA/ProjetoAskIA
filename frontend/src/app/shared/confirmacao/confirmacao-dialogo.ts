// src/app/shared/confirmacao/confirmacao-dialogo.ts
//
// O <dialog> da confirmação. Fica uma vez só no app.html; quem pergunta é o
// ConfirmacaoService.
//
// Por que <dialog> com showModal(): o navegador já cuida do que é difícil de acertar
// à mão — o resto da página fica inerte (Tab não sai da janela, leitor de tela só lê
// a janela) e Esc fecha (evento "cancel" = resposta "não").

import { DOCUMENT } from '@angular/common';
import { Component, DestroyRef, ElementRef, effect, inject, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationStart, Router } from '@angular/router';
import { filter } from 'rxjs';
import { ConfirmacaoService } from './confirmacao.service';

@Component({
  selector: 'app-confirmacao-dialogo',
  template: `
    <dialog #dialogo class="confirmacao" aria-labelledby="confirmacao-titulo"
            aria-describedby="confirmacao-texto"
            (cancel)="$event.preventDefault(); confirmacao.responder(false)">
      @if (confirmacao.aberta(); as pergunta) {
        <h2 id="confirmacao-titulo">{{ pergunta.titulo }}</h2>
        <p id="confirmacao-texto">{{ pergunta.texto }}</p>
        <div class="acoes">
          <button #cancelar type="button" class="btn-contorno" (click)="confirmacao.responder(false)">
            {{ pergunta.cancelar ?? 'Cancelar' }}
          </button>
          <button type="button" [class]="pergunta.destrutiva ? 'btn-acento destrutiva' : 'btn-acento'"
                  (click)="confirmacao.responder(true)">
            {{ pergunta.confirmar }}
          </button>
        </div>
      }
    </dialog>
  `,
  styleUrl: './confirmacao-dialogo.css',
})
export class ConfirmacaoDialogo {
  protected readonly confirmacao = inject(ConfirmacaoService);
  private readonly documento = inject(DOCUMENT);
  private readonly dialogo = viewChild.required<ElementRef<HTMLDialogElement>>('dialogo');
  private readonly botaoCancelar = viewChild<ElementRef<HTMLButtonElement>>('cancelar');
  /** Quem estava com o foco antes de abrir: ele recebe o foco de volta ao fechar. */
  private focoAnterior: HTMLElement | null = null;

  constructor() {
    effect(() => {
      const aberta = this.confirmacao.aberta();
      const cancelar = this.botaoCancelar();
      untracked(() => (aberta ? this.abrir(cancelar?.nativeElement) : this.fechar()));
    });

    // Trocou de tela com a pergunta aberta (voltar do navegador, link): a pergunta
    // era sobre a tela anterior, então vale como "não".
    inject(Router).events
      .pipe(filter(e => e instanceof NavigationStart), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => this.confirmacao.cancelar());
  }

  private abrir(cancelar: HTMLButtonElement | undefined): void {
    const dialogo = this.dialogo().nativeElement;
    if (!dialogo.open) {
      const ativo = this.documento.activeElement;
      this.focoAnterior = ativo instanceof HTMLElement ? ativo : null;
      dialogo.showModal();
    }
    // Foco inicial em "Cancelar": Enter por reflexo não confirma uma ação sem volta.
    cancelar?.focus();
  }

  private fechar(): void {
    const dialogo = this.dialogo().nativeElement;
    if (!dialogo.open) return;
    dialogo.close();
    if (this.focoAnterior?.isConnected) this.focoAnterior.focus();
    this.focoAnterior = null;
  }
}
