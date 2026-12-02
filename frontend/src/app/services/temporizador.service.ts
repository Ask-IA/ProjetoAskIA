// src/app/services/temporizador.service.ts
//
// Temporizador de estudos (pomodoro de 25 min), compartilhado pelo app inteiro.
//
// POR QUE UM SERVIÇO, E NÃO MAIS A TELA DE MATÉRIAS
// Antes o tempo vivia dentro do componente Matérias. Ao trocar de seção, o
// Angular destruía o componente, o ngOnDestroy parava o setInterval e os
// minutos se perdiam — justamente quando o aluno ia ao Ask IA tirar uma dúvida.
// Com `providedIn: 'root'`, existe uma única instância enquanto o app estiver
// aberto: trocar de tela não para a contagem.
//
// POR QUE CALCULAR PELO RELÓGIO, E NÃO TIRAR 1 SEGUNDO POR TIQUE
// Navegadores atrasam os timers de abas em segundo plano. Se a conta fosse
// "a cada tique, menos 1 segundo", o aluno que troca de aba para ver uma
// videoaula voltaria com o cronômetro quase parado. Aqui guardamos QUANDO a
// contagem começou e QUANTO já tinha passado antes da última pausa; o tempo
// restante é sempre calculado com Date.now(). O setInterval só redesenha a tela.
//
// ENCERRAR REGISTRA SOZINHO, COM "DESFAZER"
// - menos de 1 minuto: não registra (o backend recusa 0 minuto, e quase
//   sempre é um "comecei sem querer");
// - 1 minuto ou mais: avisa "X min registrados · Desfazer" e só envia ao
//   backend depois de 10 s. O envio é atrasado porque não existe
//   DELETE /api/sessoes — desfazer depois de enviado não seria possível.
//   É o mesmo padrão da remoção de tópico em Matérias.
// - completou os 25 min com o app aberto: registra do mesmo jeito.
//
// SOBREVIVE AO F5
// O estado (matéria, início, acumulado) fica no localStorage, numa chave por
// conta. Se o tempo acabou enquanto o app estava fechado, NÃO registramos
// sozinhos: o aluno pode ter largado o estudo no meio. Perguntamos.
//
// DUAS ABAS ABERTAS
// Sem cuidado, cada aba contaria sozinha e, ao completar os 25 min, as duas
// registrariam a mesma sessão (tempo em dobro no Cronograma). Duas defesas:
// - o evento "storage" avisa as outras abas quando uma começa, pausa ou
//   encerra; elas passam a mostrar o mesmo estado, sem registrar nada;
// - ao completar os 25 min, a aba só registra se "reivindicar" a sessão:
//   confere que ela ainda está salva e a apaga. A segunda aba encontra o
//   estado já apagado e não registra de novo.

import { DOCUMENT } from '@angular/common';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, forkJoin, map, of, tap } from 'rxjs';
import { EstudosService } from './estudos.service';

export const DURACAO_MS = 25 * 60 * 1000;
/**
 * Prazo do "Desfazer". Era 5 s; no teste de 01/12, 5 s se mostrou curto para achar o botão
 * e decidir. O mesmo prazo vale para remover tópico em Matérias.
 */
export const PRAZO_DESFAZER_MS = 10_000;
const DURACAO_AVISO_MS = 4000;
/** Estado salvo há mais tempo que isso é esquecido: não dá para saber o que aconteceu. */
const VALIDADE_MS = 12 * 60 * 60 * 1000;
const PREFIXO_CHAVE = 'askia-temporizador-';

export interface MateriaDoTemporizador {
  id: number;
  nome: string;
}

export interface Registro {
  materia: MateriaDoTemporizador;
  minutos: number;
}

export interface Aviso {
  texto: string;
  tipo: 'info' | 'erro';
}

interface EstadoSalvo {
  materia: MateriaDoTemporizador;
  acumuladoMs: number;
  /** null = pausado. */
  iniciadoEm: number | null;
  salvoEm: number;
}

@Injectable({ providedIn: 'root' })
export class TemporizadorService {
  private estudos = inject(EstudosService);
  private documento = inject(DOCUMENT);

  // ----- estado da contagem -----
  readonly materia = signal<MateriaDoTemporizador | null>(null);
  /** Quando a contagem atual começou (Date.now). null = parado ou pausado. */
  private readonly iniciadoEm = signal<number | null>(null);
  /** Tempo já contado antes da última pausa. */
  private readonly acumuladoMs = signal(0);
  /** Atualizado a cada tique só para a tela recalcular. */
  private readonly agora = signal(Date.now());

  readonly ativo = computed(() => this.materia() !== null);
  readonly rodando = computed(() => this.iniciadoEm() !== null);
  readonly pausado = computed(() => this.ativo() && !this.rodando());

  readonly decorridoMs = computed(() => {
    const inicio = this.iniciadoEm();
    const correndo = inicio === null ? 0 : Math.max(0, this.agora() - inicio);
    return Math.min(DURACAO_MS, this.acumuladoMs() + correndo);
  });

  readonly tempoFormatado = computed(() => {
    const restante = Math.ceil((DURACAO_MS - this.decorridoMs()) / 1000);
    const m = Math.floor(restante / 60);
    const s = restante % 60;
    return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  });

  // ----- avisos para a tela -----
  /** Registro esperando o prazo do "Desfazer". */
  readonly registroPendente = signal<Registro | null>(null);
  /** Os 25 min acabaram com o app fechado: o aluno decide se registra. */
  readonly terminouFechado = signal<Registro | null>(null);
  readonly aviso = signal<Aviso | null>(null);

  private intervalo?: ReturnType<typeof setInterval>;
  private prazoDesfazer?: ReturnType<typeof setTimeout>;
  private prazoAviso?: ReturnType<typeof setTimeout>;
  private usuarioId: number | null = null;

  constructor() {
    // A aba voltou a aparecer: atualiza na hora, sem esperar o próximo tique atrasado.
    this.documento.addEventListener('visibilitychange', () => {
      if (!this.documento.hidden && this.rodando()) this.tique();
    });
    // Outra aba mexeu no temporizador desta conta: acompanha, sem registrar nada.
    this.documento.defaultView?.addEventListener('storage', evento => {
      if (evento.key !== null && evento.key === this.chave()) this.sincronizar(evento.newValue);
    });
  }

  // ================= conta (chamado pelo AuthService) =================

  /** Carrega o temporizador salvo desta conta. Trocar de conta esquece o da anterior. */
  usarConta(usuarioId: number): void {
    if (this.usuarioId === usuarioId) return;
    this.limparMemoria();
    this.usuarioId = usuarioId;
    this.restaurar();
  }

  /**
   * Antes do logout: o que já foi estudado é registrado (sem "Desfazer" — o
   * aluno está saindo). Precisa terminar ANTES do POST /auth/logout, porque
   * depois dele a sessão não existe mais e o backend recusaria o registro.
   * Nunca dá erro: um registro que falhar não pode impedir o aluno de sair.
   */
  antesDeSair(): Observable<void> {
    const envios: Observable<unknown>[] = [];

    const pendente = this.registroPendente();
    if (pendente) {
      clearTimeout(this.prazoDesfazer);
      this.registroPendente.set(null);
      envios.push(this.enviar(pendente));
    }

    const materia = this.materia();
    const minutos = Math.round(this.decorridoMs() / 60000);
    if (materia && minutos >= 1) envios.push(this.enviar({ materia, minutos }));

    return envios.length ? forkJoin(envios).pipe(map(() => undefined)) : of(undefined);
  }

  /** Depois do logout: apaga o estado salvo desta conta e zera tudo. */
  esquecerConta(): void {
    this.removerSalvo();
    this.limparMemoria();
    this.usuarioId = null;
  }

  // ================= ações do aluno =================

  comecar(materia: MateriaDoTemporizador | null): void {
    if (this.rodando()) return;
    if (!this.materia()) {
      if (!materia) return;
      this.materia.set({ id: materia.id, nome: materia.nome });
    }
    this.iniciadoEm.set(Date.now());
    this.ligarTique();
    this.salvar();
  }

  pausar(): void {
    if (!this.rodando()) return;
    this.agora.set(Date.now());
    this.acumuladoMs.set(this.decorridoMs());
    this.iniciadoEm.set(null);
    this.desligarTique();
    this.salvar();
  }

  /** Para a contagem e registra o tempo estudado (com "Desfazer"). */
  encerrar(): void {
    const materia = this.materia();
    if (!materia) return;
    this.agora.set(Date.now());
    const minutos = Math.round(this.decorridoMs() / 60000);
    this.zerar();

    if (minutos < 1) {
      this.avisar({ texto: 'Menos de 1 minuto: nada foi registrado.', tipo: 'info' });
      return;
    }
    this.agendarRegistro({ materia, minutos });
  }

  desfazerRegistro(): void {
    if (!this.registroPendente()) return;
    clearTimeout(this.prazoDesfazer);
    this.registroPendente.set(null);
    this.avisar({ texto: 'Registro desfeito. Nada foi salvo no Cronograma.', tipo: 'info' });
  }

  confirmarTerminoFechado(): void {
    const registro = this.terminouFechado();
    if (!registro) return;
    this.terminouFechado.set(null);
    this.enviar(registro, true).subscribe();
  }

  descartarTerminoFechado(): void {
    this.terminouFechado.set(null);
  }

  fecharAviso(): void {
    clearTimeout(this.prazoAviso);
    this.aviso.set(null);
  }

  /** A matéria foi apagada (e, com ela, as sessões): o tempo dela não tem onde ser registrado. */
  materiaRemovida(materiaId: number): void {
    if (this.materia()?.id === materiaId) this.zerar();
    if (this.registroPendente()?.materia.id === materiaId) {
      clearTimeout(this.prazoDesfazer);
      this.registroPendente.set(null);
    }
    if (this.terminouFechado()?.materia.id === materiaId) this.terminouFechado.set(null);
  }

  // ================= por dentro =================

  private tique(): void {
    this.agora.set(Date.now());
    if (!this.rodando() || this.decorridoMs() < DURACAO_MS) return;

    // Completou os 25 min com o app aberto: registra como um "Encerrar" —
    // mas só uma aba registra (ver "DUAS ABAS ABERTAS" no topo).
    const materia = this.materia()!;
    const minhaSessao = this.reivindicar();
    this.zerar();
    if (minhaSessao) this.agendarRegistro({ materia, minutos: Math.round(DURACAO_MS / 60000) });
  }

  /**
   * Confere se a sessão desta aba ainda está salva (mesma matéria e mesmo início) e a apaga.
   * Se outra aba já apagou, quem registra é ela. Com o armazenamento bloqueado não há como
   * combinar com outras abas — e também não há como elas existirem com o mesmo estado.
   */
  private reivindicar(): boolean {
    const chave = this.chave();
    if (!chave) return true;
    try {
      const salvo: EstadoSalvo | null = JSON.parse(localStorage.getItem(chave) ?? 'null');
      const minha = this.estadoValido(salvo)
        && salvo.materia.id === this.materia()?.id
        && salvo.iniciadoEm === this.iniciadoEm();
      if (minha) localStorage.removeItem(chave);
      return minha;
    } catch {
      return true;
    }
  }

  /** Aplica o que outra aba salvou. Nunca registra nem salva: quem mudou já salvou. */
  private sincronizar(valor: string | null): void {
    let estado: unknown = null;
    try {
      estado = valor === null ? null : JSON.parse(valor);
    } catch {
      estado = null;
    }
    if (!this.estadoValido(estado)) {
      // A outra aba encerrou, zerou ou registrou: aqui só para de mostrar.
      this.desligarTique();
      this.materia.set(null);
      this.iniciadoEm.set(null);
      this.acumuladoMs.set(0);
      return;
    }
    this.materia.set(estado.materia);
    this.acumuladoMs.set(estado.acumuladoMs);
    this.iniciadoEm.set(estado.iniciadoEm);
    this.agora.set(Date.now());
    if (this.rodando()) this.ligarTique();
    else this.desligarTique();
  }

  private agendarRegistro(registro: Registro): void {
    // Já havia outro esperando o "Desfazer": esse vale agora.
    this.enviarPendente();
    this.registroPendente.set(registro);
    this.prazoDesfazer = setTimeout(() => this.enviarPendente(), PRAZO_DESFAZER_MS);
  }

  private enviarPendente(): void {
    const registro = this.registroPendente();
    if (!registro) return;
    clearTimeout(this.prazoDesfazer);
    this.registroPendente.set(null);
    this.enviar(registro).subscribe();
  }

  /**
   * Envia ao backend. Sucesso só vira aviso quando o aluno pediu na hora
   * (terminou com o app fechado); no fluxo normal ele já viu
   * "X min registrados · Desfazer", e repetir seria ruído.
   */
  private enviar({ materia, minutos }: Registro, avisarSucesso = false): Observable<unknown> {
    return this.estudos
      .registrarSessao({ materiaId: materia.id, minutos, anotacoes: 'Temporizador' })
      .pipe(
        tap(() => {
          if (avisarSucesso) this.avisar({ texto: `${minutos} min de ${materia.nome} salvos no Cronograma.`, tipo: 'info' });
        }),
        catchError(() => {
          this.avisar({
            texto: `Não foi possível registrar ${minutos} min de ${materia.nome}. Registre à mão no Cronograma.`,
            tipo: 'erro',
          });
          return of(null);
        })
      );
  }

  private avisar(aviso: Aviso): void {
    clearTimeout(this.prazoAviso);
    this.aviso.set(aviso);
    // Erro fica até o aluno fechar: ele precisa anotar os minutos que não entraram.
    if (aviso.tipo === 'info') {
      this.prazoAviso = setTimeout(() => this.aviso.set(null), DURACAO_AVISO_MS);
    }
  }

  private zerar(): void {
    this.desligarTique();
    this.materia.set(null);
    this.iniciadoEm.set(null);
    this.acumuladoMs.set(0);
    this.salvar();
  }

  private limparMemoria(): void {
    this.desligarTique();
    clearTimeout(this.prazoDesfazer);
    clearTimeout(this.prazoAviso);
    this.materia.set(null);
    this.iniciadoEm.set(null);
    this.acumuladoMs.set(0);
    this.registroPendente.set(null);
    this.terminouFechado.set(null);
    this.aviso.set(null);
  }

  private ligarTique(): void {
    this.desligarTique();
    this.agora.set(Date.now());
    this.intervalo = setInterval(() => this.tique(), 1000);
  }

  private desligarTique(): void {
    clearInterval(this.intervalo);
    this.intervalo = undefined;
  }

  // ----- localStorage (sempre protegido: pode estar bloqueado) -----

  private chave(): string | null {
    return this.usuarioId === null ? null : `${PREFIXO_CHAVE}${this.usuarioId}`;
  }

  private salvar(): void {
    const chave = this.chave();
    const materia = this.materia();
    if (!chave) return;
    if (!materia) {
      this.removerSalvo();
      return;
    }
    const estado: EstadoSalvo = {
      materia,
      acumuladoMs: this.acumuladoMs(),
      iniciadoEm: this.iniciadoEm(),
      salvoEm: Date.now(),
    };
    try {
      localStorage.setItem(chave, JSON.stringify(estado));
    } catch {
      // armazenamento bloqueado: o temporizador só não sobrevive ao F5
    }
  }

  private removerSalvo(): void {
    const chave = this.chave();
    if (!chave) return;
    try {
      localStorage.removeItem(chave);
    } catch {
      // nada a fazer
    }
  }

  private restaurar(): void {
    const chave = this.chave();
    if (!chave) return;

    let estado: EstadoSalvo | null = null;
    try {
      estado = JSON.parse(localStorage.getItem(chave) ?? 'null');
    } catch {
      estado = null;
    }
    if (!this.estadoValido(estado)) {
      this.removerSalvo();
      return;
    }

    const referencia = estado.iniciadoEm ?? estado.salvoEm;
    if (Date.now() - referencia > VALIDADE_MS) {
      this.removerSalvo();
      return;
    }

    this.materia.set(estado.materia);
    this.acumuladoMs.set(estado.acumuladoMs);
    this.iniciadoEm.set(estado.iniciadoEm);
    this.agora.set(Date.now());

    if (this.rodando() && this.decorridoMs() >= DURACAO_MS) {
      // Acabou com o app fechado: pergunta em vez de registrar sozinho.
      const materia = estado.materia;
      this.zerar();
      this.terminouFechado.set({ materia, minutos: Math.round(DURACAO_MS / 60000) });
      return;
    }
    if (this.rodando()) this.ligarTique();
  }

  private estadoValido(estado: unknown): estado is EstadoSalvo {
    const e = estado as EstadoSalvo | null;
    return (
      !!e &&
      typeof e.materia?.id === 'number' &&
      typeof e.materia?.nome === 'string' &&
      typeof e.acumuladoMs === 'number' &&
      e.acumuladoMs >= 0 &&
      (e.iniciadoEm === null || typeof e.iniciadoEm === 'number') &&
      typeof e.salvoEm === 'number'
    );
  }
}
