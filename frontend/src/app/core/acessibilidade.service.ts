// src/app/core/acessibilidade.service.ts
//
// Opções de acessibilidade do Ask.IA (painel "Acessibilidade").
//
// Por que existe: o público do app é quem vai fazer o ENEM, e o ENEM oferece
// atendimento especializado (prova ampliada e superampliada, ledor, videoprova
// em Libras, leitor de tela, tempo adicional...). O app precisa dar ao aluno,
// na hora de estudar, os recursos que ele vai ter na hora da prova. O resto das
// opções segue o modelo de barra de acessibilidade das provas digitais.
//
// Como funciona (mesma ideia do TemaService):
// - Cada opção vira um atributo no <html>, por exemplo
//   <html data-acess-contraste="escuro" data-acess-tamanho-texto="2">.
//   Quem desenha é o CSS (src/acessibilidade.css), que lê esses atributos.
//   Assim nenhuma tela precisa saber que a acessibilidade existe.
// - Opção no valor padrão = atributo ausente. O HTML fica limpo para quem não
//   usa nada, e o CSS só entra em ação quando o aluno pediu.
// - A escolha fica salva no navegador (localStorage, chave "askia-acessibilidade").
//   O script do index.html aplica os atributos ANTES do Angular carregar, para
//   o texto não abrir pequeno e "pular" de tamanho um instante depois.
// - Duas opções não são CSS: o leitor de texto (síntese de voz do navegador)
//   e Libras (VLibras, o tradutor oficial do governo federal). Essas ficam aqui.
//
// Signal porque o app é zoneless: é o signal que avisa o Angular para
// redesenhar o painel quando uma opção muda.

import { DOCUMENT } from '@angular/common';
import { Injectable, computed, effect, inject, signal } from '@angular/core';

export type Contraste = 'normal' | 'escuro' | 'claro';
export type Saturacao = 'normal' | 'alta' | 'baixa';
export type Alinhamento = 'normal' | 'esquerda' | 'centro' | 'direita';
export type AuxilioLeitura = 'nenhum' | 'mascara' | 'guia';

export interface ConfigAcessibilidade {
  // Recursos que o ENEM também oferece
  tamanhoTexto: number;       // índice em NIVEIS_TEXTO
  leitorTexto: boolean;       // equivale ao auxílio ledor
  libras: boolean;            // equivale à videoprova em Libras / intérprete

  // Barra de acessibilidade (modelo das provas digitais)
  contraste: Contraste;
  saturacao: Saturacao;
  monocromatico: boolean;
  alinhamento: Alinhamento;
  destacarLinks: boolean;
  destacarTitulos: boolean;
  fonteLegivel: boolean;
  cursorGrande: boolean;
  pararAnimacoes: boolean;
  auxilioLeitura: AuxilioLeitura;
  ocultarImagens: boolean;
  espacoPalavras: number;     // 0 a MAXIMO_ESPACO
  espacoLinhas: number;
  espacoLetras: number;
}

export const PADRAO: ConfigAcessibilidade = {
  tamanhoTexto: 0,
  leitorTexto: false,
  libras: false,
  contraste: 'normal',
  saturacao: 'normal',
  monocromatico: false,
  alinhamento: 'normal',
  destacarLinks: false,
  destacarTitulos: false,
  fonteLegivel: false,
  cursorGrande: false,
  pararAnimacoes: false,
  auxilioLeitura: 'nenhum',
  ocultarImagens: false,
  espacoPalavras: 0,
  espacoLinhas: 0,
  espacoLetras: 0,
};

/**
 * Tamanhos do texto. 1rem = 16 px = 12 pt no navegador, então:
 * 150% = 24 px = 18 pt  → a letra da "prova ampliada" do ENEM;
 * 200% = 32 px = 24 pt  → a letra da "prova superampliada".
 * O CSS do app usa rem em todos os tamanhos de fonte, por isso basta mudar o
 * tamanho do <html>.
 */
export const NIVEIS_TEXTO = [
  { porcento: 100, nome: 'Padrão' },
  { porcento: 125, nome: '125%' },
  { porcento: 150, nome: 'Ampliada' },
  { porcento: 175, nome: '175%' },
  { porcento: 200, nome: 'Superampliada' },
] as const;

/** Espaçamentos: 3 níveis acima do padrão (valores no acessibilidade.css). */
export const MAXIMO_ESPACO = 3;

/** Ordem em que cada opção de vários estados troca a cada toque. */
export const CICLOS = {
  contraste: ['normal', 'escuro', 'claro'],
  saturacao: ['normal', 'alta', 'baixa'],
  alinhamento: ['normal', 'esquerda', 'centro', 'direita'],
  auxilioLeitura: ['nenhum', 'mascara', 'guia'],
} as const;

export type OpcaoLigaDesliga = {
  [K in keyof ConfigAcessibilidade]: ConfigAcessibilidade[K] extends boolean ? K : never
}[keyof ConfigAcessibilidade];
export type OpcaoCiclo = keyof typeof CICLOS;
export type OpcaoNivel = 'tamanhoTexto' | 'espacoPalavras' | 'espacoLinhas' | 'espacoLetras';

const CHAVE = 'askia-acessibilidade';
const URL_VLIBRAS = 'https://vlibras.gov.br/app';

/** Elementos que o leitor de texto lê inteiros quando o aluno toca neles. */
const BLOCOS_DE_LEITURA = [
  'p', 'li', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'button', 'a', 'label', 'td', 'th',
  'dt', 'dd', 'blockquote', 'figcaption', 'summary', 'legend', '[role="button"]', '[aria-label]',
].join(', ');

/** O Chrome corta falas longas no meio; lemos em pedaços deste tamanho. */
const TAMANHO_MAXIMO_DO_PEDACO = 220;

@Injectable({ providedIn: 'root' })
export class AcessibilidadeService {
  private readonly documento = inject(DOCUMENT);
  private readonly raiz = this.documento.documentElement;

  readonly config = signal<ConfigAcessibilidade>(lerSalvo());

  /** Quantas opções estão fora do padrão (aparece no botão "Acessibilidade"). */
  readonly ativas = computed(() => {
    const atual = this.config();
    return (Object.keys(PADRAO) as (keyof ConfigAcessibilidade)[])
      .filter(chave => atual[chave] !== PADRAO[chave]).length;
  });

  // ---------- gaveta (painel) ----------
  // O botão deixou de ser flutuante: agora existe em vários lugares (menu lateral, topo do
  // celular, landing, login). A gaveta continua uma só, no app.html, e o estado fica aqui
  // para qualquer um desses botões abrir e fechar a mesma gaveta.
  readonly painelAberto = signal(false);
  /** Botão que abriu a gaveta: o foco volta para ele ao fechar (teclado e leitor de tela). */
  private origemPainel: HTMLElement | null = null;

  alternarPainel(origem: HTMLElement): void {
    if (this.painelAberto()) {
      this.fecharPainel();
      return;
    }
    this.origemPainel = origem;
    this.painelAberto.set(true);
  }

  fecharPainel(): void {
    if (!this.painelAberto()) return;
    this.painelAberto.set(false);
    // Se o botão saiu da tela (trocou de rota com a gaveta aberta), o foco fica onde está.
    if (this.origemPainel?.isConnected) this.origemPainel.focus();
    this.origemPainel = null;
  }

  // ---------- leitor de texto ----------
  readonly suportaLeitor = typeof window !== 'undefined' && 'speechSynthesis' in window;
  /** true enquanto o leitor está falando (o painel mostra "Parar leitura"). */
  readonly lendo = signal(false);
  private elementoLido: Element | null = null;
  private vozes: SpeechSynthesisVoice[] = [];

  // ---------- Libras ----------
  /** Falha ao baixar o VLibras (sem internet, site do governo fora do ar). */
  readonly erroLibras = signal(false);
  private librasPedido = false;

  constructor() {
    if (this.suportaLeitor) {
      // As vozes chegam depois: na primeira chamada a lista costuma vir vazia.
      this.vozes = speechSynthesis.getVoices();
      speechSynthesis.addEventListener('voiceschanged', () => (this.vozes = speechSynthesis.getVoices()));
    }

    // Toda mudança: redesenha (atributos), salva e liga/desliga o que é JavaScript.
    effect(() => {
      const atual = this.config();
      this.aplicarAtributos(atual);
      salvar(atual);
      this.ligarLeitor(atual.leitorTexto);
      this.ligarLibras(atual.libras);
    });
  }

  // ---------- alterações feitas pelo painel ----------

  alternar(opcao: OpcaoLigaDesliga): void {
    this.config.update(atual => ({ ...atual, [opcao]: !atual[opcao] }));
  }

  /** Passa para o próximo estado (ex.: contraste normal → escuro → claro → normal). */
  proximo(opcao: OpcaoCiclo): void {
    const estados = CICLOS[opcao] as readonly string[];
    this.config.update(atual => {
      const indice = estados.indexOf(atual[opcao] as string);
      return { ...atual, [opcao]: estados[(indice + 1) % estados.length] };
    });
  }

  /** Sobe ou desce um nível (tamanho do texto e espaçamentos), sem passar dos limites. */
  ajustar(opcao: OpcaoNivel, passo: 1 | -1): void {
    const maximo = opcao === 'tamanhoTexto' ? NIVEIS_TEXTO.length - 1 : MAXIMO_ESPACO;
    this.config.update(atual => ({
      ...atual,
      [opcao]: Math.min(maximo, Math.max(0, atual[opcao] + passo)),
    }));
  }

  restaurarPadrao(): void {
    this.config.set({ ...PADRAO });
  }

  // ---------- atributos no <html> ----------

  private aplicarAtributos(atual: ConfigAcessibilidade): void {
    for (const chave of Object.keys(PADRAO) as (keyof ConfigAcessibilidade)[]) {
      const nome = nomeDoAtributo(chave);
      const valor = atual[chave];
      if (valor === PADRAO[chave]) {
        this.raiz.removeAttribute(nome);
      } else {
        this.raiz.setAttribute(nome, valor === true ? 'sim' : String(valor));
      }
    }
  }

  // ---------- leitor de texto (equivale ao auxílio ledor do ENEM) ----------
  //
  // Ligado, todo toque num texto faz o navegador ler aquele trecho em voz alta.
  // Se o aluno selecionou um pedaço, lê só a seleção. O clique continua
  // funcionando normalmente (um botão lido também é apertado), como na barra
  // de acessibilidade das provas digitais.
  //
  // Não substitui um leitor de tela de verdade (NVDA, DosVox), que é o que o
  // ENEM usa para quem é cego: é para quem enxerga mas lê com dificuldade.

  private leitorLigado = false;

  private ligarLeitor(ligar: boolean): void {
    if (!this.suportaLeitor || ligar === this.leitorLigado) return;
    this.leitorLigado = ligar;
    if (ligar) {
      // Fase de captura: lê mesmo que a tela pare a propagação do clique.
      this.documento.addEventListener('click', this.aoClicar, true);
      this.documento.addEventListener('keydown', this.aoTeclar, true);
    } else {
      this.documento.removeEventListener('click', this.aoClicar, true);
      this.documento.removeEventListener('keydown', this.aoTeclar, true);
      this.pararLeitura();
    }
  }

  private readonly aoClicar = (evento: MouseEvent): void => {
    const selecao = this.documento.getSelection()?.toString().trim() ?? '';
    if (selecao) {
      this.ler(selecao, null);
      return;
    }
    const alvo = evento.target instanceof Element ? evento.target : null;
    const bloco = alvo?.closest(BLOCOS_DE_LEITURA) ?? alvo;
    if (!bloco) return;

    // Tocar de novo no trecho que está sendo lido = parar.
    if (bloco === this.elementoLido && this.lendo()) {
      this.pararLeitura();
      return;
    }
    const texto = bloco.getAttribute('aria-label') || (bloco as HTMLElement).innerText || '';
    this.ler(texto, bloco);
  };

  private readonly aoTeclar = (evento: KeyboardEvent): void => {
    if (evento.key === 'Escape' && this.lendo()) this.pararLeitura();
  };

  ler(texto: string, elemento: Element | null): void {
    const limpo = texto.replace(/\s+/g, ' ').trim();
    if (!this.suportaLeitor || !limpo) return;

    this.pararLeitura();
    const voz = this.vozes.find(v => v.lang.toLowerCase().replace('_', '-') === 'pt-br')
      ?? this.vozes.find(v => v.lang.toLowerCase().startsWith('pt'));

    const pedacos = dividirEmPedacos(limpo);
    pedacos.forEach((pedaco, i) => {
      const fala = new SpeechSynthesisUtterance(pedaco);
      fala.lang = 'pt-BR';
      if (voz) fala.voice = voz;
      if (i === pedacos.length - 1) {
        fala.onend = () => this.marcarLido(null);
        fala.onerror = () => this.marcarLido(null);
      }
      speechSynthesis.speak(fala);
    });
    this.marcarLido(elemento);
    this.lendo.set(true);
  }

  pararLeitura(): void {
    if (this.suportaLeitor) speechSynthesis.cancel();
    this.marcarLido(null);
  }

  /** Contorna o trecho que está sendo lido (classe .acess-lendo no CSS). */
  private marcarLido(elemento: Element | null): void {
    this.elementoLido?.classList.remove('acess-lendo');
    this.elementoLido = elemento;
    elemento?.classList.add('acess-lendo');
    if (!elemento) this.lendo.set(false);
  }

  // ---------- Libras (equivale à videoprova em Libras do ENEM) ----------
  //
  // VLibras: tradutor de português para Libras do governo federal, gratuito,
  // com um avatar 3D. Só é baixado quando o aluno liga a opção (são alguns MB
  // vindos de vlibras.gov.br). Depois de baixado não dá para "descarregar":
  // desligar apenas esconde o botão dele.

  private ligarLibras(ligar: boolean): void {
    const caixa = this.documento.querySelector<HTMLElement>('[vw]');
    if (!ligar) {
      caixa?.style.setProperty('display', 'none', 'important');
      return;
    }
    if (caixa) {
      caixa.style.removeProperty('display');
    } else {
      // Marcação oficial do VLibras, direto no <body> (fora das telas do Angular).
      const nova = this.documento.createElement('div');
      nova.setAttribute('vw', '');
      nova.className = 'enabled';
      nova.innerHTML = '<div vw-access-button class="active"></div>'
        + '<div vw-plugin-wrapper><div class="vw-plugin-top-wrapper"></div></div>';
      this.documento.body.appendChild(nova);
    }
    if (this.librasPedido) return;

    this.librasPedido = true;
    this.erroLibras.set(false);
    const script = this.documento.createElement('script');
    script.src = `${URL_VLIBRAS}/vlibras-plugin.js`;
    script.async = true;
    script.onload = () => {
      const janela = window as unknown as { VLibras?: { Widget: new (url: string) => unknown } };
      if (!janela.VLibras) {
        this.falhaLibras();
        return;
      }
      new janela.VLibras.Widget(URL_VLIBRAS);
      // O VLibras se monta no evento "load" da página, que num app Angular já
      // passou há muito tempo quando o aluno liga a opção. Disparamos de novo.
      if (this.documento.readyState === 'complete' && typeof window.onload === 'function') {
        window.onload(new Event('load'));
      }
    };
    script.onerror = () => this.falhaLibras();
    this.documento.body.appendChild(script);
  }

  private falhaLibras(): void {
    this.librasPedido = false;
    this.erroLibras.set(true);
    this.documento.querySelector('[vw]')?.remove();
    this.config.update(atual => ({ ...atual, libras: false }));
  }
}

// ---------- funções puras (testadas em acessibilidade.service.spec.ts) ----------

/** tamanhoTexto → data-acess-tamanho-texto. O script do index.html faz a mesma conta. */
export function nomeDoAtributo(chave: string): string {
  return 'data-acess-' + chave.replace(/[A-Z]/g, letra => '-' + letra.toLowerCase());
}

/**
 * Lê a escolha salva. Qualquer coisa estranha (JSON quebrado, chave que não
 * existe mais, tipo errado, nível fora do limite) volta para o padrão — um
 * valor salvo por uma versão antiga do app nunca pode quebrar a tela.
 */
export function normalizar(bruto: unknown): ConfigAcessibilidade {
  const config: ConfigAcessibilidade = { ...PADRAO };
  if (!bruto || typeof bruto !== 'object') return config;
  const salvo = bruto as Record<string, unknown>;
  const destino = config as unknown as Record<string, unknown>;

  for (const chave of Object.keys(PADRAO) as (keyof ConfigAcessibilidade)[]) {
    const valor = salvo[chave];
    const padrao = PADRAO[chave];
    if (typeof valor !== typeof padrao) continue;

    if (typeof valor === 'number') {
      const maximo = chave === 'tamanhoTexto' ? NIVEIS_TEXTO.length - 1 : MAXIMO_ESPACO;
      if (Number.isInteger(valor) && valor >= 0 && valor <= maximo) destino[chave] = valor;
    } else if (typeof valor === 'string') {
      const estados = CICLOS[chave as OpcaoCiclo] as readonly string[] | undefined;
      if (estados?.includes(valor)) destino[chave] = valor;
    } else {
      destino[chave] = valor;
    }
  }
  return config;
}

/** Corta o texto em frases de até TAMANHO_MAXIMO_DO_PEDACO caracteres. */
export function dividirEmPedacos(texto: string): string[] {
  const frases = texto.split(/(?<=[.!?;:])\s+/);
  const pedacos: string[] = [];
  let atual = '';
  for (const frase of frases) {
    if ((atual + ' ' + frase).trim().length <= TAMANHO_MAXIMO_DO_PEDACO) {
      atual = (atual + ' ' + frase).trim();
      continue;
    }
    if (atual) pedacos.push(atual);
    // Frase sozinha maior que o limite: corta nos espaços.
    atual = '';
    for (const palavra of frase.split(' ')) {
      if ((atual + ' ' + palavra).trim().length > TAMANHO_MAXIMO_DO_PEDACO && atual) {
        pedacos.push(atual);
        atual = palavra;
      } else {
        atual = (atual + ' ' + palavra).trim();
      }
    }
  }
  if (atual) pedacos.push(atual);
  return pedacos;
}

function lerSalvo(): ConfigAcessibilidade {
  try {
    return normalizar(JSON.parse(localStorage.getItem(CHAVE) ?? 'null'));
  } catch {
    return { ...PADRAO };
  }
}

function salvar(config: ConfigAcessibilidade): void {
  try {
    // Salva só o que mudou: fica menor e um padrão novo numa versão futura vale
    // para quem nunca mexeu naquela opção.
    const mudou = Object.fromEntries(
      (Object.keys(PADRAO) as (keyof ConfigAcessibilidade)[])
        .filter(chave => config[chave] !== PADRAO[chave])
        .map(chave => [chave, config[chave]]),
    );
    if (Object.keys(mudou).length) {
      localStorage.setItem(CHAVE, JSON.stringify(mudou));
    } else {
      localStorage.removeItem(CHAVE);
    }
  } catch {
    // navegador com armazenamento bloqueado: as opções valem só nesta visita
  }
}
