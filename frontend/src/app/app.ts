import { Component, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { PainelAcessibilidade } from './shared/painel-acessibilidade/painel-acessibilidade';
import { ConfirmacaoDialogo } from './shared/confirmacao/confirmacao-dialogo';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, PainelAcessibilidade, ConfirmacaoDialogo],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App {
  protected readonly title = signal('ask-ia');
}
