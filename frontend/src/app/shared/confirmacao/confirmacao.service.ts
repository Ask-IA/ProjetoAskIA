// src/app/shared/confirmacao/confirmacao.service.ts
//
// Pergunta de confirmação no visual do app, no lugar do confirm() do navegador.
//
// Por que trocar: o confirm() nativo tem o visual do navegador (não o do app), não
// diz qual é a ação no botão (só "OK" e "Cancelar") e, no celular, aparece com o
// endereço do site como título. Aqui o botão diz o que vai acontecer ("Excluir prova"),
// fica vermelho quando não tem volta, e o foco começa em "Cancelar" — Enter por
// reflexo não apaga nada.
//
// Uso:  if (!(await this.confirmacao.perguntar({ ... }))) return;
// O desenho fica no ConfirmacaoDialogo, uma vez só no app.html.

import { Injectable, signal } from '@angular/core';

export interface PerguntaConfirmacao {
  titulo: string;
  /** A consequência, dita com todas as letras ("Isso não pode ser desfeito."). */
  texto: string;
  /** Nome da ação no botão de confirmar: "Excluir prova", "Entregar"… nunca "OK". */
  confirmar: string;
  /** Rótulo do botão que desiste. Padrão: "Cancelar". */
  cancelar?: string;
  /** true = ação sem volta: o botão de confirmar fica vermelho. */
  destrutiva?: boolean;
}

interface PerguntaAberta extends PerguntaConfirmacao {
  responder: (confirmou: boolean) => void;
}

@Injectable({ providedIn: 'root' })
export class ConfirmacaoService {
  /** A pergunta na tela agora (no máximo uma). */
  readonly aberta = signal<PerguntaAberta | null>(null);

  perguntar(pergunta: PerguntaConfirmacao): Promise<boolean> {
    // Uma pergunta nova responde "não" à anterior, que ficaria esperando para sempre.
    this.responder(false);
    return new Promise<boolean>(resolve => {
      this.aberta.set({ ...pergunta, responder: resolve });
    });
  }

  /** Fecha a pergunta aberta (se houver) com a resposta dada. */
  responder(confirmou: boolean): void {
    const atual = this.aberta();
    if (!atual) return;
    this.aberta.set(null);
    atual.responder(confirmou);
  }

  /** Fecha sem confirmar: tempo do simulado acabou, trocou de tela etc. */
  cancelar(): void {
    this.responder(false);
  }
}
