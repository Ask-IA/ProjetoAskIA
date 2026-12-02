// src/app/shared/painel-acessibilidade/painel-acessibilidade.ts
//
// A gaveta com as opções de acessibilidade.
//
// Fica no app.html (raiz), não no layout: assim funciona em TODAS as telas —
// landing, login, cadastro e simulado também. Quem precisa de letra ampliada
// precisa dela já para conseguir fazer login.
//
// 02/12: o botão que abre a gaveta saiu daqui (era flutuante e, no celular, cobria
// botões das telas). Agora é o BotaoAcessibilidade, colocado no menu lateral, no
// topo do conteúdo no celular, na landing e no login. Aberto/fechado fica no
// AcessibilidadeService, para qualquer um desses botões controlar a mesma gaveta.
//
// Este componente só desenha e repassa os toques. O estado, a persistência,
// o leitor de texto e o VLibras ficam no AcessibilidadeService; o visual de
// cada opção fica em src/acessibilidade.css.

import { DOCUMENT } from '@angular/common';
import { Component, ElementRef, computed, effect, inject, viewChild } from '@angular/core';
import {
  AcessibilidadeService, CICLOS, MAXIMO_ESPACO, NIVEIS_TEXTO, OpcaoCiclo,
  OpcaoLigaDesliga, OpcaoNivel, PADRAO,
} from '../../core/acessibilidade.service';
import { Icone } from '../icone';

type Opcao =
  | { tipo: 'liga'; opcao: OpcaoLigaDesliga; rotulo: string }
  | { tipo: 'ciclo'; opcao: OpcaoCiclo; rotulo: string; nomes: Record<string, string> };

/** As opções da grade, na ordem do modelo das provas digitais. */
const OPCOES: Opcao[] = [
  { tipo: 'ciclo', opcao: 'contraste', rotulo: 'Contraste',
    nomes: { normal: 'Desligado', escuro: 'Escuro', claro: 'Claro' } },
  { tipo: 'ciclo', opcao: 'saturacao', rotulo: 'Saturação',
    nomes: { normal: 'Desligada', alta: 'Alta', baixa: 'Baixa' } },
  { tipo: 'liga', opcao: 'monocromatico', rotulo: 'Monocromático' },
  { tipo: 'ciclo', opcao: 'alinhamento', rotulo: 'Posição do texto',
    nomes: { normal: 'Original', esquerda: 'Esquerda', centro: 'Centro', direita: 'Direita' } },
  { tipo: 'liga', opcao: 'destacarLinks', rotulo: 'Destacar links' },
  { tipo: 'liga', opcao: 'destacarTitulos', rotulo: 'Destacar títulos' },
  { tipo: 'liga', opcao: 'fonteLegivel', rotulo: 'Fonte legível' },
  { tipo: 'liga', opcao: 'cursorGrande', rotulo: 'Cursor grande' },
  { tipo: 'liga', opcao: 'pararAnimacoes', rotulo: 'Parar animações' },
  { tipo: 'ciclo', opcao: 'auxilioLeitura', rotulo: 'Auxílio de leitura',
    nomes: { nenhum: 'Desligado', mascara: 'Máscara', guia: 'Guia' } },
  { tipo: 'liga', opcao: 'ocultarImagens', rotulo: 'Ocultar imagens' },
];

const ESPACAMENTOS: { opcao: OpcaoNivel; rotulo: string }[] = [
  { opcao: 'espacoPalavras', rotulo: 'Espaço entre palavras' },
  { opcao: 'espacoLinhas', rotulo: 'Altura da linha' },
  { opcao: 'espacoLetras', rotulo: 'Espaço entre letras' },
];

@Component({
  selector: 'app-painel-acessibilidade',
  imports: [Icone],
  templateUrl: './painel-acessibilidade.html',
  styleUrl: './painel-acessibilidade.css',
  host: { '(document:keydown.escape)': 'fechar()' },
})
export class PainelAcessibilidade {
  protected readonly acess = inject(AcessibilidadeService);
  private readonly raiz = inject(DOCUMENT).documentElement;

  protected readonly opcoes = OPCOES;
  protected readonly espacamentos = ESPACAMENTOS;
  protected readonly niveisTexto = NIVEIS_TEXTO;
  protected readonly maximoEspaco = MAXIMO_ESPACO;

  protected readonly config = this.acess.config;
  protected readonly nivelTexto = computed(() => NIVEIS_TEXTO[this.config().tamanhoTexto]);

  private readonly titulo = viewChild<ElementRef<HTMLElement>>('titulo');

  constructor() {
    // Ao abrir, o foco vai para o título da gaveta: quem usa teclado ou leitor
    // de tela fica sabendo que ela abriu e começa a navegar dali.
    effect(() => {
      if (this.acess.painelAberto()) this.titulo()?.nativeElement.focus();
    });

    // Auxílio de leitura: a máscara/guia segue o ponteiro (e o foco do teclado).
    effect(onCleanup => {
      if (this.config().auxilioLeitura === 'nenhum') return;
      const doc = this.raiz.ownerDocument;
      doc.addEventListener('pointermove', this.moverAuxilio, { passive: true });
      doc.addEventListener('focusin', this.focarAuxilio);
      onCleanup(() => {
        doc.removeEventListener('pointermove', this.moverAuxilio);
        doc.removeEventListener('focusin', this.focarAuxilio);
      });
    });
  }

  protected fechar(): void {
    this.acess.fecharPainel();
  }

  protected tocar(opcao: Opcao): void {
    if (opcao.tipo === 'liga') {
      this.acess.alternar(opcao.opcao);
    } else {
      this.acess.proximo(opcao.opcao);
    }
  }

  protected ligado(opcao: OpcaoLigaDesliga | OpcaoCiclo): boolean {
    return this.config()[opcao] !== PADRAO[opcao];
  }

  protected estado(opcao: Opcao): string {
    if (opcao.tipo === 'liga') return this.config()[opcao.opcao] ? 'Ligado' : 'Desligado';
    return opcao.nomes[this.config()[opcao.opcao] as string];
  }

  /** Bolinhas embaixo das opções de vários estados (uma por estado além do padrão). */
  protected bolinhas(opcao: Opcao): { acesa: boolean }[] {
    if (opcao.tipo === 'liga') return [];
    const estados = CICLOS[opcao.opcao] as readonly string[];
    const atual = estados.indexOf(this.config()[opcao.opcao] as string);
    return estados.slice(1).map((_, i) => ({ acesa: i + 1 === atual }));
  }

  protected valorNivel(opcao: OpcaoNivel): number {
    return this.config()[opcao];
  }

  protected nomeEspaco(nivel: number): string {
    return nivel === 0 ? 'Padrão' : `Nível ${nivel}`;
  }

  protected ajustar(opcao: OpcaoNivel, passo: 1 | -1): void {
    this.acess.ajustar(opcao, passo);
  }

  // Posição da máscara/guia vai numa variável CSS do <html>, sem passar pelo
  // Angular: o ponteiro mexe dezenas de vezes por segundo e não há nada na
  // tela do Angular para redesenhar.
  private readonly moverAuxilio = (evento: PointerEvent): void => {
    this.raiz.style.setProperty('--acess-y', `${evento.clientY}px`);
  };

  private readonly focarAuxilio = (evento: FocusEvent): void => {
    if (!(evento.target instanceof Element)) return;
    const caixa = evento.target.getBoundingClientRect();
    this.raiz.style.setProperty('--acess-y', `${caixa.top + caixa.height / 2}px`);
  };
}
