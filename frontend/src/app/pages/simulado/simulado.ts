// src/app/pages/simulado/simulado.ts
//
// Fazendo um simulado com prova real do ENEM, e a correção depois de entregar.
//
// - O RELÓGIO vem do servidor: ao abrir, o backend diz quantos segundos faltam
//   (restanteSegundos), e a tela só conta para baixo a partir disso. Recarregar a página,
//   trocar de aparelho ou fechar o navegador não pausa nem zera o tempo.
// - As RESPOSTAS ficam salvas neste navegador enquanto o aluno responde (localStorage, com
//   try/catch — aba anônima ou armazenamento bloqueado não quebram a tela) e só vão para o
//   servidor ao entregar. Quem corrige é o backend, com o gabarito oficial.
// - Quando o tempo acaba, o simulado é entregue sozinho com o que estiver marcado — como no ENEM.
// - Questão com gráfico, figura ou tabela: o texto extraído do PDF perde a imagem, então a
//   página original aparece junto (aberta por padrão quando a questão depende dela).

import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AreaEnem, NOME_AREA, classeArea } from '../../core/areas';
import {
  ItemResultado, ProvasService, QuestaoSimulado, ResultadoSimulado, Simulado,
  relogio, tempoPorExtenso, urlDaImagem,
} from '../../services/provas.service';
import { Icone } from '../../shared/icone';
import { ConfirmacaoService } from '../../shared/confirmacao/confirmacao.service';

type Estado = 'carregando' | 'fazendo' | 'entregando' | 'resultado' | 'erro';
type FiltroResultado = 'todas' | 'erradas' | 'brancas';

const LETRAS = ['A', 'B', 'C', 'D', 'E'];
/** Abaixo disso o relógio fica em destaque. */
const ALERTA_SEGUNDOS = 10 * 60;

@Component({
  selector: 'app-simulado',
  standalone: true,
  imports: [RouterLink, DatePipe, Icone],
  templateUrl: './simulado.html',
  styleUrl: './simulado.css',
  host: { class: 'pagina' },
})
export class SimuladoPagina implements OnInit {
  private provas = inject(ProvasService);
  private confirmacao = inject(ConfirmacaoService);
  private rota = inject(ActivatedRoute);
  private router = inject(Router);
  private destroyRef = inject(DestroyRef);

  readonly letras = LETRAS;
  readonly nomeArea = NOME_AREA;
  readonly classeArea = classeArea;
  readonly tempo = tempoPorExtenso;
  readonly imagem = urlDaImagem;

  estado = signal<Estado>('carregando');
  erro = signal('');
  simulado = signal<Simulado | null>(null);
  resultado = signal<ResultadoSimulado | null>(null);

  indice = signal(0);
  respostas = signal<Record<number, string>>({});
  /** Questões com a página original aberta (id → aberta?). */
  paginaAberta = signal<Record<number, boolean>>({});
  mostrarMapa = signal(false);
  entregaAutomatica = signal(false);

  // relógio
  private prazoEm = 0;
  agora = signal(Date.now());
  private tique: ReturnType<typeof setInterval> | null = null;

  // resultado
  filtro = signal<FiltroResultado>('todas');
  abertaNoResultado = signal<number | null>(null);

  readonly atual = computed<QuestaoSimulado | null>(() => this.simulado()?.questoes[this.indice()] ?? null);
  readonly total = computed(() => this.simulado()?.questoes.length ?? 0);
  readonly respondidas = computed(() => Object.keys(this.respostas()).length);
  readonly emBranco = computed(() => this.total() - this.respondidas());
  readonly restante = computed(() => Math.max(0, Math.round((this.prazoEm - this.agora()) / 1000)));
  readonly relogioTexto = computed(() => relogio(this.restante()));
  readonly alerta = computed(() => this.restante() <= ALERTA_SEGUNDOS);
  readonly paginaAtualAberta = computed(() => {
    const q = this.atual();
    if (!q) return false;
    const escolha = this.paginaAberta()[q.id];
    return escolha ?? q.dependeImagem;
  });

  readonly itensFiltrados = computed<ItemResultado[]>(() => {
    const r = this.resultado();
    if (!r) return [];
    switch (this.filtro()) {
      case 'erradas': return r.itens.filter(i => i.acertou === false && i.resposta !== null);
      case 'brancas': return r.itens.filter(i => i.resposta === null);
      default: return r.itens;
    }
  });
  readonly percentual = computed(() => {
    const r = this.resultado();
    return !r || r.validas === 0 ? null : Math.round((r.acertos / r.validas) * 100);
  });

  constructor() {
    // Salva as respostas a cada mudança (sobrevive a recarregar a página).
    effect(() => {
      const s = this.simulado();
      const respostas = this.respostas();
      if (s && this.estado() === 'fazendo') salvar(chave(s.id), respostas);
    });
    // Tempo esgotado: entrega sozinho, uma vez.
    effect(() => {
      if (this.estado() === 'fazendo' && this.simulado() && this.restante() === 0 && !this.entregaAutomatica()) {
        this.entregaAutomatica.set(true);
        this.entregar(true);
      }
    });
    this.destroyRef.onDestroy(() => this.pararRelogio());
  }

  ngOnInit(): void {
    const id = Number(this.rota.snapshot.paramMap.get('id'));
    if (!id) {
      this.falhar('Simulado não encontrado.');
      return;
    }
    this.provas.buscarSimulado(id).subscribe({
      next: s => this.comecar(s),
      // Não está mais em andamento: talvez já tenha sido entregue — mostra a correção.
      error: () => this.provas.resultadoSimulado(id).subscribe({
        next: r => this.mostrarResultado(r),
        error: (e: HttpErrorResponse) => this.falhar(mensagemDe(e, 'Não foi possível abrir esse simulado.')),
      }),
    });
  }

  private comecar(s: Simulado): void {
    this.simulado.set(s);
    this.respostas.set(carregar(chave(s.id), new Set(s.questoes.map(q => q.id))));
    this.prazoEm = Date.now() + s.restanteSegundos * 1000;
    this.agora.set(Date.now());
    this.estado.set('fazendo');
    this.tique = setInterval(() => this.agora.set(Date.now()), 1000);
  }

  // ---------- respondendo ----------

  marcar(questao: QuestaoSimulado, letra: string): void {
    this.respostas.update(r => {
      const novo = { ...r };
      if (novo[questao.id] === letra) delete novo[questao.id]; // tocar de novo desmarca
      else novo[questao.id] = letra;
      return novo;
    });
  }

  irPara(i: number): void {
    if (i < 0 || i >= this.total()) return;
    this.indice.set(i);
    this.mostrarMapa.set(false);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  alternarPagina(questao: QuestaoSimulado): void {
    const aberta = this.paginaAtualAberta();
    this.paginaAberta.update(p => ({ ...p, [questao.id]: !aberta }));
  }

  respostaDe(questao: QuestaoSimulado): string | undefined {
    return this.respostas()[questao.id];
  }

  // ---------- entregando ----------

  async entregar(automatica = false): Promise<void> {
    const s = this.simulado();
    if (!s || this.estado() !== 'fazendo') return;
    if (automatica) {
      // O tempo acabou com a pergunta "Entregar?" ou "Desistir?" aberta: ela perde o sentido.
      this.confirmacao.cancelar();
    } else {
      const brancas = this.emBranco();
      const confirmou = await this.confirmacao.perguntar({
        titulo: 'Entregar o simulado?',
        texto: brancas > 0
          ? `Você deixou ${brancas} ${brancas === 1 ? 'questão' : 'questões'} em branco. Depois de entregar, não dá para mudar as respostas.`
          : 'Depois de entregar, não dá para mudar as respostas.',
        confirmar: 'Entregar',
        cancelar: 'Continuar fazendo',
      });
      // Enquanto a pergunta estava aberta, o tempo pode ter acabado (entrega automática).
      if (!confirmou || this.estado() !== 'fazendo') return;
    }
    this.estado.set('entregando');
    this.provas.entregarSimulado(s.id, this.respostas()).subscribe({
      next: r => {
        apagar(chave(s.id));
        this.mostrarResultado(r);
      },
      error: (e: HttpErrorResponse) => {
        // As respostas continuam salvas neste navegador: dá para tentar de novo.
        this.estado.set('fazendo');
        this.erro.set(mensagemDe(e, 'Não foi possível entregar agora. Suas respostas estão salvas — tente de novo.'));
      },
    });
  }

  async desistir(): Promise<void> {
    const s = this.simulado();
    if (!s) return;
    const confirmou = await this.confirmacao.perguntar({
      titulo: 'Desistir deste simulado?',
      texto: 'Ele não é corrigido e não entra no seu histórico. As respostas marcadas até agora se perdem.',
      confirmar: 'Desistir',
      cancelar: 'Continuar fazendo',
      destrutiva: true,
    });
    if (!confirmou || this.estado() !== 'fazendo') return;
    this.provas.abandonarSimulado(s.id).subscribe({
      next: () => {
        apagar(chave(s.id));
        this.router.navigateByUrl('/app/provas');
      },
      error: (e: HttpErrorResponse) => this.erro.set(mensagemDe(e, 'Não foi possível desistir agora.')),
    });
  }

  private mostrarResultado(r: ResultadoSimulado): void {
    this.pararRelogio();
    this.resultado.set(r);
    this.estado.set('resultado');
    window.scrollTo({ top: 0 });
  }

  // ---------- resultado ----------

  /** Errou ou deixou em branco uma questão que tem gabarito: vale oferecer o Ask IA. */
  podePerguntar(item: ItemResultado): boolean {
    return item.acertou === false && !!item.correta;
  }

  /**
   * Pergunta pronta para o Ask IA sobre uma questão errada. Leva o enunciado (cortado se for
   * muito longo, para não gastar a cota de tokens do plano gratuito), as alternativas, o
   * gabarito oficial e a resposta do aluno. O Ask IA NÃO vê figuras, gráficos e tabelas: por
   * isso a tela avisa ao lado do link.
   */
  perguntaSobre(item: ItemResultado): string {
    const r = this.resultado();
    const enunciado = cortar(item.enunciado, 1200);
    const alternativas = item.alternativas
      .map((alt, i) => `${LETRAS[i]}) ${cortar(alt, 200)}`)
      .join(' ');
    const marcada = item.resposta ? `Eu marquei ${item.resposta}.` : 'Deixei em branco.';
    return `Questão ${item.numero} do ${r?.prova ?? 'ENEM'}. ${enunciado} Alternativas: ${alternativas} ` +
      `Gabarito oficial: ${item.correta}. ${marcada} Me explique por que a resposta certa é ${item.correta}` +
      `${item.resposta ? ' e onde eu errei' : ''}.`;
  }

  alternarItem(item: ItemResultado): void {
    this.abertaNoResultado.set(this.abertaNoResultado() === item.questaoId ? null : item.questaoId);
  }

  percentualArea(acertos: number, validas: number): number {
    return validas === 0 ? 0 : Math.round((acertos / validas) * 100);
  }

  area(a: string): AreaEnem {
    return a as AreaEnem;
  }

  // ---------- auxiliares ----------

  private falhar(mensagem: string): void {
    this.pararRelogio();
    this.erro.set(mensagem);
    this.estado.set('erro');
  }

  private pararRelogio(): void {
    if (this.tique) {
      clearInterval(this.tique);
      this.tique = null;
    }
  }
}

// ---------- rascunho das respostas (localStorage, sempre protegido) ----------

function chave(id: number): string {
  return `askia.simulado.${id}.respostas`;
}

function salvar(chaveStorage: string, respostas: Record<number, string>): void {
  try {
    localStorage.setItem(chaveStorage, JSON.stringify(respostas));
  } catch {
    // armazenamento indisponível: as respostas só vivem na memória desta aba
  }
}

/** Só aceita respostas de questões deste simulado e letras válidas (o storage pode ter lixo). */
function carregar(chaveStorage: string, idsValidos: Set<number>): Record<number, string> {
  try {
    const bruto = localStorage.getItem(chaveStorage);
    if (!bruto) return {};
    const lido = JSON.parse(bruto) as Record<string, unknown>;
    const limpo: Record<number, string> = {};
    for (const [id, letra] of Object.entries(lido)) {
      if (idsValidos.has(Number(id)) && typeof letra === 'string' && LETRAS.includes(letra)) {
        limpo[Number(id)] = letra;
      }
    }
    return limpo;
  } catch {
    return {};
  }
}

function apagar(chaveStorage: string): void {
  try {
    localStorage.removeItem(chaveStorage);
  } catch {
    // nada a fazer
  }
}

function mensagemDe(erro: HttpErrorResponse, padrao: string): string {
  const mensagem = erro.error?.message;
  return typeof mensagem === 'string' && mensagem ? mensagem : padrao;
}

/** Corta textos longos no limite, sem partir a última palavra. */
function cortar(texto: string, limite: number): string {
  const limpo = texto.replace(/\s+/g, ' ').trim();
  if (limpo.length <= limite) return limpo;
  const corte = limpo.slice(0, limite);
  return corte.slice(0, corte.lastIndexOf(' ') > 0 ? corte.lastIndexOf(' ') : limite) + '… (texto cortado)';
}
