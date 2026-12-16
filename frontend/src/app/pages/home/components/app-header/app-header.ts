import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Icone } from '../../../../shared/icone';
import { BotaoAcessibilidade } from '../../../../shared/botao-acessibilidade/botao-acessibilidade';
import { TemaService } from '../../../../core/tema.service';

@Component({
  selector: 'app-header',
  imports: [RouterLink, Icone, BotaoAcessibilidade],
  templateUrl: './app-header.html',
  styleUrl: './app-header.css',
  host: { '(keydown.escape)': 'fecharMenu()' },
})
export class AppHeader {
  // Mesmo TemaService do app logado: landing e Painel compartilham o toggle
  protected readonly tema = inject(TemaService);

  // signal: o app é zoneless
  readonly menuAberto = signal(false);

  alternarMenu(): void {
    this.menuAberto.update(aberto => !aberto);
  }

  fecharMenu(): void {
    this.menuAberto.set(false);
  }
}
