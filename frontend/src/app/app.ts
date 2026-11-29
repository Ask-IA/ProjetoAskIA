import { Component, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { PainelAcessibilidade } from './shared/painel-acessibilidade/painel-acessibilidade';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, PainelAcessibilidade],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App {
  protected readonly title = signal('ask-ia');
}
