// src/app/services/provas.service.ts
//
// Provas reais do ENEM enviadas pelos alunos (upload do PDF) e simulados com elas.
//
// - POST /api/provas (multipart): envia o PDF do caderno de UM dia (Humanas = 1º dia,
//   Exatas = 2º dia), com o gabarito oficial opcional. Volta na hora com status PROCESSANDO:
//   a extração das questões roda em segundo plano no backend, e a tela consulta
//   GET /api/provas/{id} até virar PRONTA ou ERRO.
// - Simulado: o gabarito nunca vem antes da entrega, e o TEMPO é contado no servidor —
//   recarregar a página retoma o mesmo simulado com o relógio certo.
// - imagemUrl vem relativa ("/api/provas/3/paginas/12"): use urlDaImagem() para montar o
//   endereço completo (em dev o backend está em outra porta).

import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../environments/environment';
import { AreaEnem } from '../core/areas';

export type DiaProva = 'HUMANAS' | 'EXATAS';
export type StatusProva = 'PROCESSANDO' | 'PRONTA' | 'ERRO';
export type Lingua = 'INGLES' | 'ESPANHOL';
/** 'DIA' = a prova inteira; ou uma área. */
export type EscopoSimulado = 'DIA' | AreaEnem;

export interface AreaDaProva {
  area: AreaEnem;
  questoes: number;
  comGabarito: number;
}

export interface Prova {
  id: number;
  ano: number;
  dia: DiaProva;
  caderno: string | null;
  fonte: string;
  nomeArquivo: string;
  status: StatusProva;
  mensagemStatus: string | null;
  totalPaginas: number;
  totalQuestoes: number;
  questoesComGabarito: number;
  gabaritoOficial: boolean;
  areas: AreaDaProva[];
  enviadaPorMim: boolean;
  criadaEm: string;
  processadaEm: string | null;
}

export interface EnviarProva {
  arquivo: File;
  gabarito?: File | null;
  gabaritoTexto?: string;
  ano: number;
  dia: DiaProva;
  caderno?: string;
  fonte?: string;
}

export interface QuestaoSimulado {
  id: number;
  numero: number;
  area: AreaEnem;
  lingua: Lingua | null;
  enunciado: string;
  alternativas: string[];
  pagina: number;
  imagemUrl: string;
  dependeImagem: boolean;
  /** false = anulada ou ainda sem gabarito oficial: não vale ponto. */
  contaPonto: boolean;
}

export interface Simulado {
  id: number;
  provaId: number;
  prova: string;
  escopo: EscopoSimulado;
  lingua: Lingua | null;
  status: 'EM_ANDAMENTO' | 'ENTREGUE' | 'ABANDONADO';
  iniciadoEm: string;
  /** Já inclui o tempo adicional, quando `tempoAdicional` é true. */
  limiteSegundos: number;
  /** Feito com o tempo adicional do atendimento especializado do ENEM. */
  tempoAdicional: boolean;
  /** Calculado no servidor no momento da resposta (negativo = estourou o tempo). */
  restanteSegundos: number;
  questoes: QuestaoSimulado[];
}

export interface ItemResultado {
  questaoId: number;
  numero: number;
  area: AreaEnem;
  lingua: Lingua | null;
  enunciado: string;
  alternativas: string[];
  resposta: string | null;
  correta: string | null;
  anulada: boolean;
  /** null = não contou ponto (anulada ou sem gabarito). */
  acertou: boolean | null;
  imagemUrl: string;
}

export interface ResultadoSimulado {
  id: number;
  provaId: number;
  prova: string;
  escopo: EscopoSimulado;
  acertos: number;
  validas: number;
  respondidas: number;
  totalQuestoes: number;
  duracaoSegundos: number;
  limiteSegundos: number;
  tempoAdicional: boolean;
  /** Compara com o limite que já inclui o tempo adicional. */
  dentroDoTempo: boolean;
  entregueEm: string;
  porArea: { area: AreaEnem; acertos: number; validas: number }[];
  itens: ItemResultado[];
}

export interface SimuladoResumo {
  id: number;
  prova: string;
  escopo: EscopoSimulado;
  acertos: number;
  validas: number;
  totalQuestoes: number;
  duracaoSegundos: number;
  limiteSegundos: number;
  tempoAdicional: boolean;
  entregueEm: string;
}

/** Questão real do ENEM no formato do Quiz (correta = índice). */
export interface QuestaoEnemQuiz {
  enunciado: string;
  alternativas: string[];
  correta: number;
  explicacao: string;
  fonte: string;
  imagemUrl: string;
  dependeImagem: boolean;
}

@Injectable({ providedIn: 'root' })
export class ProvasService {
  private http = inject(HttpClient);
  private readonly api = `${environment.apiUrl}/api`;

  // ---------- provas ----------

  listar(): Observable<Prova[]> {
    return this.http.get<Prova[]>(`${this.api}/provas`);
  }

  buscar(id: number): Observable<Prova> {
    return this.http.get<Prova>(`${this.api}/provas/${id}`);
  }

  enviar(dados: EnviarProva): Observable<Prova> {
    const form = new FormData();
    form.append('arquivo', dados.arquivo, dados.arquivo.name);
    if (dados.gabarito) form.append('gabarito', dados.gabarito, dados.gabarito.name);
    if (dados.gabaritoTexto?.trim()) form.append('gabaritoTexto', dados.gabaritoTexto.trim());
    form.append('ano', String(dados.ano));
    form.append('dia', dados.dia);
    if (dados.caderno?.trim()) form.append('caderno', dados.caderno.trim());
    if (dados.fonte?.trim()) form.append('fonte', dados.fonte.trim());
    return this.http.post<Prova>(`${this.api}/provas`, form);
  }

  enviarGabarito(provaId: number, gabarito: File | null, gabaritoTexto: string): Observable<Prova> {
    const form = new FormData();
    if (gabarito) form.append('gabarito', gabarito, gabarito.name);
    if (gabaritoTexto.trim()) form.append('gabaritoTexto', gabaritoTexto.trim());
    return this.http.post<Prova>(`${this.api}/provas/${provaId}/gabarito`, form);
  }

  excluir(provaId: number): Observable<void> {
    return this.http.delete<void>(`${this.api}/provas/${provaId}`);
  }

  /** Questões reais (com gabarito oficial) para o Quiz de uma matéria. */
  questoesParaQuiz(area: AreaEnem, materia: string, quantidade = 10): Observable<QuestaoEnemQuiz[]> {
    return this.http.get<QuestaoEnemQuiz[]>(`${this.api}/provas/questoes/quiz`, {
      params: { area, materia, quantidade },
    });
  }

  // ---------- simulados ----------

  iniciarSimulado(provaId: number, escopo: EscopoSimulado, lingua: Lingua | null, tempoAdicional = false): Observable<Simulado> {
    return this.http.post<Simulado>(`${this.api}/simulados`, { provaId, escopo, lingua, tempoAdicional });
  }

  /** O simulado em andamento, ou null (o backend responde 204 quando não há). */
  simuladoEmAndamento(): Observable<Simulado | null> {
    return this.http.get<Simulado | null>(`${this.api}/simulados/em-andamento`, { observe: 'response' })
      .pipe(map(r => (r.status === 204 ? null : r.body)));
  }

  buscarSimulado(id: number): Observable<Simulado> {
    return this.http.get<Simulado>(`${this.api}/simulados/${id}`);
  }

  entregarSimulado(id: number, respostas: Record<number, string>): Observable<ResultadoSimulado> {
    return this.http.post<ResultadoSimulado>(`${this.api}/simulados/${id}/entregar`, { respostas });
  }

  resultadoSimulado(id: number): Observable<ResultadoSimulado> {
    return this.http.get<ResultadoSimulado>(`${this.api}/simulados/${id}/resultado`);
  }

  abandonarSimulado(id: number): Observable<void> {
    return this.http.post<void>(`${this.api}/simulados/${id}/abandonar`, {});
  }

  historicoSimulados(): Observable<SimuladoResumo[]> {
    return this.http.get<SimuladoResumo[]>(`${this.api}/simulados/historico`);
  }
}

/** Endereço completo de uma imagem de página (o backend devolve o caminho relativo). */
export function urlDaImagem(caminho: string): string {
  return `${environment.apiUrl}${caminho}`;
}

/** "ENEM 2023 · 2º dia (Exatas)" */
export function descreverProva(p: Pick<Prova, 'ano' | 'dia' | 'caderno'>): string {
  const dia = p.dia === 'HUMANAS' ? '1º dia (Humanas)' : '2º dia (Exatas)';
  return `ENEM ${p.ano} · ${dia}${p.caderno ? ' · ' + p.caderno : ''}`;
}

/** 5400 → "1 h 30 min"; 95 → "1 min 35 s"; 40 → "40 s". */
export function tempoPorExtenso(segundos: number): string {
  const s = Math.max(0, Math.round(segundos));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  if (h > 0) return m > 0 ? `${h} h ${m} min` : `${h} h`;
  if (m > 0) return r > 0 ? `${m} min ${r} s` : `${m} min`;
  return `${r} s`;
}

/** Relógio "01:23:45" (ou "23:45" abaixo de 1 hora). */
export function relogio(segundos: number): string {
  const s = Math.max(0, Math.floor(segundos));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  const dois = (n: number) => String(n).padStart(2, '0');
  return h > 0 ? `${h}:${dois(m)}:${dois(r)}` : `${dois(m)}:${dois(r)}`;
}
