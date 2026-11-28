// src/app/pages/quiz/quiz.ts
//
// Quiz por matéria, gerado pela IA (OpenAI, via backend) a partir das
// matérias/tópicos que o aluno já cadastrou em Matérias.
//
// O que chega de forma assíncrona (lista de matérias, questões geradas
// pela IA) fica em signals — no modo zoneless é o que faz a tela redesenhar.
//
// - certo e errado com ícone e TEXTO ("Resposta certa", "Sua resposta"),
//   não só borda verde e vermelha (WCAG 1.4.1; o daltonismo mais comum
//   confunde justamente vermelho e verde);
// - uma linha de explicação por questão;
// - no resultado, um botão leva aos flashcards.

import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { EvolucaoQuiz, OrigemQuiz, QuestaoQuiz, RevisaoService } from '../../services/revisao.service';
import { EstudosService, Materia } from '../../services/estudos.service';
import { ProvasService, urlDaImagem } from '../../services/provas.service';
import { NOME_AREA, areaDaMateria } from '../../core/areas';
import { Icone } from '../../shared/icone';

@Component({
  selector: 'app-quiz',
  standalone: true,
  imports: [FormsModule, RouterLink, Icone, DecimalPipe],
  templateUrl: './quiz.html',
  styleUrl: './quiz.css',
  host: { class: 'pagina' },
})
export class Quiz implements OnInit {
  private revisao = inject(RevisaoService);
  private estudos = inject(EstudosService);
  private provas = inject(ProvasService);

  readonly letras = ['A', 'B', 'C', 'D', 'E'];
  readonly imagem = urlDaImagem;

  materias = signal<Materia[]>([]);
  questoes = signal<QuestaoQuiz[]>([]);
  gerando = signal(false);
  terminou = signal(false);
  erro = signal('');

  indice = signal(0);
  respostaSelecionada = signal<number | null>(null);
  respondida = signal(false);
  acertos = signal(0);

  materiaEscolhida = signal<Materia | null>(null);

  /** De onde veio o lote atual: IA (gerado agora), BANCO (curado pela equipe) ou ENEM (provas reais). */
  origem = signal<OrigemQuiz>('IA');
  doBanco = computed(() => this.origem() === 'BANCO');
  /** Página original aberta na questão atual (questões do ENEM com gráfico/figura). */
  paginaAberta = signal(false);

  /** Área do ENEM da matéria escolhida (pelo nome) — sem área, não há questões do ENEM para ela. */
  areaEscolhida = computed(() => areaDaMateria(this.materiaEscolhida()?.nome));
  nomeAreaEscolhida = computed(() => {
    const area = this.areaEscolhida();
    return area ? NOME_AREA[area] : '';
  });

  /** Quando o quiz atual começou — cronômetro simples para medir o tempo gasto na rodada
   *  (ver RevisaoService.registrarTentativaQuiz): acertar rápido e acertar devagar não são o
   *  mesmo sinal de domínio do assunto, mas antes a tela não registrava tempo nenhum. */
  private inicioEm = 0;
  /** Evolução devolvida pelo backend depois de registrar o resultado desta rodada. */
  evolucao = signal<EvolucaoQuiz | null>(null);

  atual = computed<QuestaoQuiz | null>(() => this.questoes()[this.indice()] ?? null);
  acertouAtual = computed(() => this.respostaSelecionada() === this.atual()?.correta);
  foiBem = computed(() => this.acertos() >= this.questoes().length * 0.7);

  ngOnInit(): void {
    this.estudos.listarMaterias().subscribe({
      next: m => this.materias.set(m),
      error: () => this.erro.set('Não foi possível carregar suas matérias.'),
    });
  }

  gerar(): void {
    const materia = this.materiaEscolhida();
    if (!materia) return;
    this.gerando.set(true);
    this.erro.set('');

    this.revisao.gerarQuiz(materia.id).subscribe({
      next: resultado => {
        this.gerando.set(false);
        this.comecarRodada(resultado.itens, resultado.doBanco ? 'BANCO' : 'IA');
      },
      error: () => {
        this.gerando.set(false);
        this.erro.set('Não foi possível gerar o quiz agora — nem pela IA, nem pelo banco de questões. Tente de novo em instantes.');
      },
    });
  }

  /** Puxa questões prontas do banco curado pela equipe — não usa IA, não gasta cota. */
  praticarComBanco(): void {
    const materia = this.materiaEscolhida();
    if (!materia) return;
    this.gerando.set(true);
    this.erro.set('');

    this.revisao.quizDoBanco(materia.nome).subscribe({
      next: questoes => {
        this.gerando.set(false);
        if (questoes.length === 0) {
          this.erro.set(`Ainda não há banco de questões pronto para "${materia.nome}". Tente gerar com a IA.`);
          return;
        }
        this.comecarRodada(questoes, 'BANCO');
      },
      error: () => {
        this.gerando.set(false);
        this.erro.set('Não foi possível carregar o banco de questões agora.');
      },
    });
  }

  /**
   * Questões REAIS do ENEM (provas enviadas em Provas, com gabarito oficial) da área da
   * matéria — de preferência já classificadas com essa matéria. Não usa IA.
   */
  praticarComEnem(): void {
    const materia = this.materiaEscolhida();
    const area = this.areaEscolhida();
    if (!materia || !area) return;
    this.gerando.set(true);
    this.erro.set('');

    this.provas.questoesParaQuiz(area, materia.nome).subscribe({
      next: questoes => {
        this.gerando.set(false);
        if (questoes.length === 0) {
          this.erro.set(`Ainda não há questões do ENEM com gabarito para ${this.nomeAreaEscolhida()}. `
            + 'Envie uma prova (com o gabarito) em Provas.');
          return;
        }
        this.comecarRodada(questoes, 'ENEM');
      },
      error: () => {
        this.gerando.set(false);
        this.erro.set('Não foi possível carregar as questões do ENEM agora.');
      },
    });
  }

  private comecarRodada(questoes: QuestaoQuiz[], origem: OrigemQuiz): void {
    this.origem.set(origem);
    this.questoes.set(questoes);
    this.indice.set(0);
    this.acertos.set(0);
    this.terminou.set(false);
    this.respondida.set(false);
    this.respostaSelecionada.set(null);
    this.evolucao.set(null);
    this.paginaAberta.set(!!questoes[0]?.dependeImagem);
    this.inicioEm = Date.now();
  }

  confirmar(): void {
    if (this.respostaSelecionada() === null || this.respondida()) return;
    this.respondida.set(true);
    if (this.acertouAtual()) {
      this.acertos.update(n => n + 1);
    }
  }

  proxima(): void {
    if (this.indice() + 1 >= this.questoes().length) {
      this.terminou.set(true);
      this.registrarResultado();
      return;
    }
    this.indice.update(i => i + 1);
    this.respondida.set(false);
    this.respostaSelecionada.set(null);
    this.paginaAberta.set(!!this.atual()?.dependeImagem);
  }

  refazer(): void {
    this.questoes.set([]);
    this.terminou.set(false);
    this.evolucao.set(null);
    this.materiaEscolhida.set(null);
  }

  /** Manda o resultado da rodada pro backend, para entrar no histórico de evolução — se isso
   *  falhar (rede, sessão expirada), o aluno já viu o resultado na tela, então não vale a pena
   *  incomodar com um erro por algo que é só um registro em segundo plano. */
  private registrarResultado(): void {
    const materia = this.materiaEscolhida();
    if (!materia) return;
    const duracaoSegundos = Math.max(0, Math.round((Date.now() - this.inicioEm) / 1000));
    const origem = this.origem();

    this.revisao.registrarResultadoQuiz(materia.id, this.questoes().length, this.acertos(), duracaoSegundos, origem)
      .subscribe({
        next: evolucao => this.evolucao.set(evolucao),
        error: () => this.evolucao.set(null),
      });
  }
}
