// src/app/pages/provas/provas.ts
//
// Provas reais do ENEM: o aluno envia o PDF do caderno (Humanas = 1º dia, Exatas = 2º dia),
// de preferência junto com o PDF do gabarito oficial, e depois faz simulados com tempo.
//
// - O upload responde na hora com a prova em PROCESSANDO; enquanto houver alguma assim na
//   lista, a tela consulta o backend a cada poucos segundos até ela virar PRONTA ou ERRO.
// - Sem gabarito oficial as questões não valem ponto: a tela diz isso e oferece enviar o
//   gabarito depois (qualquer aluno pode completar a prova de outro).
// - Simulado em andamento aparece no topo, para retomar (o tempo continua contando no servidor).

import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AreaEnem, NOME_AREA, classeArea } from '../../core/areas';
import {
  DiaProva, EscopoSimulado, Lingua, Prova, ProvasService, Simulado, SimuladoResumo,
  descreverProva, tempoPorExtenso,
} from '../../services/provas.service';
import { Icone } from '../../shared/icone';
import { ConfirmacaoService } from '../../shared/confirmacao/confirmacao.service';

/** Mesmo limite do backend (spring.servlet.multipart.max-file-size). */
const TAMANHO_MAXIMO_MB = 40;
const INTERVALO_DE_CONSULTA_MS = 4000;

interface ConfigSimulado {
  escopo: EscopoSimulado;
  lingua: Lingua;
  /** Tempo adicional do atendimento especializado do ENEM. */
  tempoAdicional: boolean;
}

/** Mesma regra do backend (EstruturaEnem): 60 min no dia inteiro; 40 s por questão numa área. */
const TEMPO_ADICIONAL_DIA_SEGUNDOS = 60 * 60;
const TEMPO_ADICIONAL_POR_QUESTAO_SEGUNDOS = TEMPO_ADICIONAL_DIA_SEGUNDOS / 90;

@Component({
  selector: 'app-provas',
  standalone: true,
  imports: [FormsModule, RouterLink, DatePipe, Icone],
  templateUrl: './provas.html',
  styleUrl: './provas.css',
  host: { class: 'pagina' },
})
export class Provas implements OnInit {
  private provas = inject(ProvasService);
  private confirmacao = inject(ConfirmacaoService);
  private router = inject(Router);
  private destroyRef = inject(DestroyRef);

  readonly classeArea = classeArea;
  readonly nomeArea = NOME_AREA;
  readonly descrever = descreverProva;
  readonly tempo = tempoPorExtenso;
  readonly anoAtual = new Date().getFullYear();

  lista = signal<Prova[]>([]);
  carregando = signal(true);
  erroLista = signal('');
  emAndamento = signal<Simulado | null>(null);
  historico = signal<SimuladoResumo[]>([]);

  // ---------- formulário de envio ----------
  mostrarForm = signal(false);
  dia = signal<DiaProva>('HUMANAS');
  ano = signal<number | null>(this.anoAtual - 1);
  caderno = signal('');
  fonte = signal('');
  arquivo = signal<File | null>(null);
  gabarito = signal<File | null>(null);
  gabaritoTexto = signal('');
  colarGabarito = signal(false);
  enviando = signal(false);
  erroEnvio = signal('');
  avisoEnvio = signal('');

  podeEnviar = computed(() => !!this.arquivo() && !!this.ano() && !this.enviando());

  // ---------- ações por prova ----------
  /** Prova com o painel "Fazer simulado" aberto, e a configuração escolhida nele. */
  simuladoAberto = signal<number | null>(null);
  config = signal<ConfigSimulado>({ escopo: 'DIA', lingua: 'INGLES', tempoAdicional: false });
  iniciando = signal(false);
  erroAcao = signal<{ provaId: number; mensagem: string } | null>(null);

  gabaritoAberto = signal<number | null>(null);
  novoGabarito = signal<File | null>(null);
  novoGabaritoTexto = signal('');
  enviandoGabarito = signal(false);

  private consulta: ReturnType<typeof setInterval> | null = null;

  ngOnInit(): void {
    this.carregar();
    this.provas.simuladoEmAndamento().subscribe({
      next: s => this.emAndamento.set(s),
      error: () => this.emAndamento.set(null),
    });
    this.provas.historicoSimulados().subscribe({
      next: h => this.historico.set(h),
      error: () => this.historico.set([]),
    });
    this.destroyRef.onDestroy(() => this.pararConsulta());
  }

  carregar(): void {
    this.carregando.set(true);
    this.erroLista.set('');
    this.provas.listar().subscribe({
      next: lista => {
        this.lista.set(lista);
        this.carregando.set(false);
        this.acompanharProcessamento();
      },
      error: () => {
        this.carregando.set(false);
        this.erroLista.set('Não foi possível carregar as provas.');
      },
    });
  }

  // ---------- envio ----------

  escolherArquivo(evento: Event, alvo: 'prova' | 'gabarito' | 'novoGabarito'): void {
    const entrada = evento.target as HTMLInputElement;
    const arquivo = entrada.files?.[0] ?? null;
    this.erroEnvio.set('');
    if (arquivo && arquivo.size > TAMANHO_MAXIMO_MB * 1024 * 1024) {
      this.erroEnvio.set(`O arquivo passou de ${TAMANHO_MAXIMO_MB} MB.`);
      entrada.value = '';
      return;
    }
    if (alvo === 'prova') this.arquivo.set(arquivo);
    else if (alvo === 'gabarito') this.gabarito.set(arquivo);
    else this.novoGabarito.set(arquivo);
  }

  enviar(): void {
    const arquivo = this.arquivo();
    const ano = this.ano();
    if (!arquivo || !ano || this.enviando()) return;
    this.enviando.set(true);
    this.erroEnvio.set('');
    this.avisoEnvio.set('');

    this.provas.enviar({
      arquivo, ano, dia: this.dia(),
      gabarito: this.gabarito(),
      gabaritoTexto: this.colarGabarito() ? this.gabaritoTexto() : '',
      caderno: this.caderno(), fonte: this.fonte(),
    }).subscribe({
      next: prova => {
        this.enviando.set(false);
        this.lista.update(l => [prova, ...l]);
        this.avisoEnvio.set('Prova enviada! Estamos lendo as questões — isso leva de alguns segundos a poucos minutos.');
        this.arquivo.set(null);
        this.gabarito.set(null);
        this.gabaritoTexto.set('');
        this.caderno.set('');
        this.mostrarForm.set(false);
        this.acompanharProcessamento();
      },
      error: (erro: HttpErrorResponse) => {
        this.enviando.set(false);
        this.erroEnvio.set(mensagemDe(erro, 'Não foi possível enviar a prova agora.'));
      },
    });
  }

  // ---------- acompanhar o processamento ----------

  private acompanharProcessamento(): void {
    const pendentes = this.lista().some(p => p.status === 'PROCESSANDO');
    if (!pendentes) {
      this.pararConsulta();
      return;
    }
    if (this.consulta) return;
    this.consulta = setInterval(() => {
      for (const prova of this.lista().filter(p => p.status === 'PROCESSANDO')) {
        this.provas.buscar(prova.id).subscribe({
          next: atualizada => {
            this.lista.update(l => l.map(p => (p.id === atualizada.id ? atualizada : p)));
            if (atualizada.status !== 'PROCESSANDO') this.acompanharProcessamento();
          },
          error: () => {},
        });
      }
    }, INTERVALO_DE_CONSULTA_MS);
  }

  private pararConsulta(): void {
    if (this.consulta) {
      clearInterval(this.consulta);
      this.consulta = null;
    }
  }

  // ---------- simulado ----------

  abrirSimulado(prova: Prova): void {
    this.erroAcao.set(null);
    this.gabaritoAberto.set(null);
    this.simuladoAberto.set(this.simuladoAberto() === prova.id ? null : prova.id);
    // O tempo adicional é do aluno, não da prova: fica marcado ao trocar de prova.
    this.config.update(c => ({ escopo: 'DIA', lingua: 'INGLES', tempoAdicional: c.tempoAdicional }));
  }

  mudarEscopo(escopo: EscopoSimulado): void {
    this.config.update(c => ({ ...c, escopo }));
  }

  mudarLingua(lingua: Lingua): void {
    this.config.update(c => ({ ...c, lingua }));
  }

  mudarTempoAdicional(tempoAdicional: boolean): void {
    this.config.update(c => ({ ...c, tempoAdicional }));
  }

  /** A escolha de língua só aparece quando o simulado inclui as questões de Inglês/Espanhol. */
  temLinguaEstrangeira(prova: Prova): boolean {
    const escopo = this.config().escopo;
    const temLinguagens = prova.areas.some(a => a.area === 'linguagens');
    return temLinguagens && (escopo === 'DIA' || escopo === 'linguagens');
  }

  /** Mesma regra do backend (EstruturaEnem): o dia inteiro tem o tempo oficial; uma área, 3 min por questão. */
  duracaoPrevista(prova: Prova, escopo: EscopoSimulado): string {
    if (escopo === 'DIA') {
      const minutos = prova.ano >= 2017
        ? (prova.dia === 'HUMANAS' ? 330 : 300)
        : (prova.dia === 'HUMANAS' ? 270 : 330);
      return tempoPorExtenso(minutos * 60);
    }
    const questoes = this.questoesDaArea(prova, escopo);
    return questoes === null ? '' : tempoPorExtenso(questoes * 180);
  }

  /** Quanto o tempo adicional acrescenta no escopo escolhido (ex.: "30 min"). */
  acrescimoTempoAdicional(prova: Prova, escopo: EscopoSimulado): string {
    if (escopo === 'DIA') return tempoPorExtenso(TEMPO_ADICIONAL_DIA_SEGUNDOS);
    const questoes = this.questoesDaArea(prova, escopo);
    return questoes === null ? '' : tempoPorExtenso(questoes * TEMPO_ADICIONAL_POR_QUESTAO_SEGUNDOS);
  }

  /** Questões que o aluno faz numa área (null se a prova não tem a área). */
  private questoesDaArea(prova: Prova, area: EscopoSimulado): number | null {
    const dados = prova.areas.find(a => a.area === area);
    if (!dados) return null;
    // Na área de Linguagens o aluno faz só UMA língua estrangeira (5 das 10 questões de língua).
    return area === 'linguagens' ? Math.max(dados.questoes - 5, 0) : dados.questoes;
  }

  async iniciar(prova: Prova): Promise<void> {
    if (this.iniciando()) return;
    const { escopo, lingua, tempoAdicional } = this.config();
    if (this.emAndamento()) {
      const confirmou = await this.confirmacao.perguntar({
        titulo: 'Você tem um simulado em andamento',
        texto: 'Começar este abandona o outro: ele não é entregue e não entra no seu histórico.',
        confirmar: 'Abandonar e começar',
        cancelar: 'Manter o outro',
        destrutiva: true,
      });
      if (!confirmou || this.iniciando()) return;
    }
    this.iniciando.set(true);
    this.erroAcao.set(null);
    this.provas.iniciarSimulado(prova.id, escopo, this.temLinguaEstrangeira(prova) ? lingua : null, tempoAdicional).subscribe({
      next: simulado => {
        this.iniciando.set(false);
        this.router.navigate(['/app/simulado', simulado.id]);
      },
      error: (erro: HttpErrorResponse) => {
        this.iniciando.set(false);
        this.erroAcao.set({ provaId: prova.id, mensagem: mensagemDe(erro, 'Não foi possível começar o simulado.') });
      },
    });
  }

  // ---------- gabarito enviado depois ----------

  abrirGabarito(prova: Prova): void {
    this.erroAcao.set(null);
    this.simuladoAberto.set(null);
    this.novoGabarito.set(null);
    this.novoGabaritoTexto.set('');
    this.gabaritoAberto.set(this.gabaritoAberto() === prova.id ? null : prova.id);
  }

  enviarGabarito(prova: Prova): void {
    if (this.enviandoGabarito()) return;
    if (!this.novoGabarito() && !this.novoGabaritoTexto().trim()) {
      this.erroAcao.set({ provaId: prova.id, mensagem: 'Escolha o PDF do gabarito ou cole o gabarito no campo.' });
      return;
    }
    this.enviandoGabarito.set(true);
    this.erroAcao.set(null);
    this.provas.enviarGabarito(prova.id, this.novoGabarito(), this.novoGabaritoTexto()).subscribe({
      next: atualizada => {
        this.enviandoGabarito.set(false);
        this.gabaritoAberto.set(null);
        this.lista.update(l => l.map(p => (p.id === atualizada.id ? atualizada : p)));
        this.acompanharProcessamento();
      },
      error: (erro: HttpErrorResponse) => {
        this.enviandoGabarito.set(false);
        this.erroAcao.set({ provaId: prova.id, mensagem: mensagemDe(erro, 'Não foi possível enviar o gabarito.') });
      },
    });
  }

  // ---------- exclusão ----------

  async excluir(prova: Prova): Promise<void> {
    const confirmou = await this.confirmacao.perguntar({
      titulo: 'Excluir esta prova?',
      texto: `"${descreverProva(prova)}" sai da lista de provas. Isso não pode ser desfeito.`,
      confirmar: 'Excluir prova',
      destrutiva: true,
    });
    if (!confirmou) return;
    this.provas.excluir(prova.id).subscribe({
      next: () => this.lista.update(l => l.filter(p => p.id !== prova.id)),
      error: (erro: HttpErrorResponse) =>
        this.erroAcao.set({ provaId: prova.id, mensagem: mensagemDe(erro, 'Não foi possível excluir a prova.') }),
    });
  }

  // ---------- auxiliares de tela ----------

  restanteDoAndamento(s: Simulado): string {
    return s.restanteSegundos > 0 ? `faltam ${tempoPorExtenso(s.restanteSegundos)}` : 'tempo esgotado';
  }

  percentual(acertos: number, validas: number): number {
    return validas === 0 ? 0 : Math.round((acertos / validas) * 100);
  }

  areaDe(area: string): AreaEnem {
    return area as AreaEnem;
  }
}

/** O backend responde erros como { message } (GlobalExceptionHandler). */
function mensagemDe(erro: HttpErrorResponse, padrao: string): string {
  if (erro.status === 413) return 'O arquivo passou do tamanho máximo permitido (40 MB).';
  const mensagem = erro.error?.message;
  return typeof mensagem === 'string' && mensagem ? mensagem : padrao;
}
