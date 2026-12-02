import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { DURACAO_MS, PRAZO_DESFAZER_MS, TemporizadorService } from './temporizador.service';
import { environment } from '../../environments/environment';

const API_SESSOES = `${environment.apiUrl}/api/sessoes`;
const MATEMATICA = { id: 3, nome: 'Matemática' };
const MINUTO = 60 * 1000;

describe('TemporizadorService', () => {
  let service: TemporizadorService;
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00'));
    localStorage.clear();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(TemporizadorService);
    http = TestBed.inject(HttpTestingController);
    service.usarConta(1);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('conta pelo relógio: um tique atrasado não faz o tempo andar mais devagar', () => {
    service.comecar(MATEMATICA);
    // Simula a aba em segundo plano: o relógio anda 10 min sem nenhum tique.
    vi.setSystemTime(Date.now() + 10 * MINUTO);
    vi.advanceTimersByTime(1000); // o primeiro tique depois da volta
    expect(service.tempoFormatado()).toBe('14:59');
  });

  it('pausar congela o tempo e continuar retoma de onde parou', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(5 * MINUTO);
    service.pausar();
    vi.advanceTimersByTime(30 * MINUTO);
    expect(service.tempoFormatado()).toBe('20:00');
    expect(service.pausado()).toBe(true);

    service.comecar(null);
    vi.advanceTimersByTime(MINUTO);
    expect(service.tempoFormatado()).toBe('19:00');
  });

  it('encerrar registra os minutos só depois do prazo do Desfazer', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(14 * MINUTO);
    service.encerrar();

    expect(service.ativo()).toBe(false);
    expect(service.registroPendente()).toEqual({ materia: MATEMATICA, minutos: 14 });
    http.expectNone(API_SESSOES);

    // Aos 5 s ainda dá para desfazer: nada foi enviado.
    vi.advanceTimersByTime(5000);
    http.expectNone(API_SESSOES);
    vi.advanceTimersByTime(PRAZO_DESFAZER_MS - 5000);

    const req = http.expectOne(API_SESSOES);
    expect(req.request.body).toEqual({ materiaId: 3, minutos: 14, anotacoes: 'Temporizador' });
    req.flush({ id: 1, materiaId: 3, minutos: 14 });
  });

  it('desfazer cancela o envio', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(14 * MINUTO);
    service.encerrar();
    service.desfazerRegistro();
    vi.advanceTimersByTime(PRAZO_DESFAZER_MS + 5000);
    http.expectNone(API_SESSOES);
  });

  it('menos de 1 minuto não registra nada', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(25_000);
    service.encerrar();
    expect(service.registroPendente()).toBeNull();
    vi.advanceTimersByTime(PRAZO_DESFAZER_MS + 5000);
    http.expectNone(API_SESSOES);
  });

  it('completar os 25 min com o app aberto registra sozinho, com Desfazer', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(DURACAO_MS);
    expect(service.ativo()).toBe(false);
    expect(service.registroPendente()).toEqual({ materia: MATEMATICA, minutos: 25 });
    vi.advanceTimersByTime(PRAZO_DESFAZER_MS);
    http.expectOne(API_SESSOES).flush({});
  });

  it('sobrevive ao F5: outra instância do serviço retoma a contagem', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(10 * MINUTO);

    const outro = TestBed.runInInjectionContext(() => new TemporizadorService());
    outro.usarConta(1);
    expect(outro.materia()).toEqual(MATEMATICA);
    expect(outro.tempoFormatado()).toBe('15:00');
    expect(outro.rodando()).toBe(true);
  });

  it('se acabou com o app fechado, pergunta em vez de registrar sozinho', () => {
    service.comecar(MATEMATICA);
    vi.setSystemTime(Date.now() + 2 * 60 * MINUTO); // voltou 2 h depois

    const outro = TestBed.runInInjectionContext(() => new TemporizadorService());
    outro.usarConta(1);
    expect(outro.ativo()).toBe(false);
    expect(outro.terminouFechado()).toEqual({ materia: MATEMATICA, minutos: 25 });
    http.expectNone(API_SESSOES);
  });

  it('o temporizador de uma conta não aparece para outra', () => {
    service.comecar(MATEMATICA);
    service.usarConta(2);
    expect(service.ativo()).toBe(false);
  });

  it('antes de sair, registra o tempo estudado; depois esquece tudo', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(12 * MINUTO);

    let terminou = false;
    service.antesDeSair().subscribe(() => (terminou = true));
    const req = http.expectOne(API_SESSOES);
    expect(req.request.body.minutos).toBe(12);
    req.flush({});
    expect(terminou).toBe(true);

    service.esquecerConta();
    expect(localStorage.getItem('askia-temporizador-1')).toBeNull();
  });

  it('sair não trava se o registro falhar', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(12 * MINUTO);
    let terminou = false;
    service.antesDeSair().subscribe(() => (terminou = true));
    http.expectOne(API_SESSOES).flush('erro', { status: 401, statusText: 'Unauthorized' });
    expect(terminou).toBe(true);
  });

  it('remover a matéria descarta o temporizador dela', () => {
    service.comecar(MATEMATICA);
    vi.advanceTimersByTime(5 * MINUTO);
    service.materiaRemovida(MATEMATICA.id);
    expect(service.ativo()).toBe(false);
    vi.advanceTimersByTime(PRAZO_DESFAZER_MS + 5000);
    http.expectNone(API_SESSOES);
  });

  // ----- duas abas abertas -----

  /** Outra aba do mesmo navegador: outra instância, o mesmo localStorage. */
  function outraAba(): TemporizadorService {
    const aba = TestBed.runInInjectionContext(() => new TemporizadorService());
    aba.usarConta(1);
    return aba;
  }

  /** O navegador avisa as OUTRAS abas quando o localStorage muda (no teste, disparamos à mão). */
  function avisarOutrasAbas(): void {
    const chave = 'askia-temporizador-1';
    window.dispatchEvent(new StorageEvent('storage', { key: chave, newValue: localStorage.getItem(chave) }));
  }

  it('completar os 25 min com duas abas abertas registra uma vez só', () => {
    service.comecar(MATEMATICA);
    const abaB = outraAba(); // abriu a segunda aba com o temporizador rodando
    expect(abaB.rodando()).toBe(true);

    vi.advanceTimersByTime(DURACAO_MS);
    // As duas abas chegaram aos 25 min, mas só uma reivindicou a sessão.
    const pendentes = [service.registroPendente(), abaB.registroPendente()].filter(r => r !== null);
    expect(pendentes.length).toBe(1);

    vi.advanceTimersByTime(PRAZO_DESFAZER_MS);
    http.expectOne(API_SESSOES).flush({});
  });

  it('encerrar numa aba faz a outra parar, sem registrar de novo', () => {
    service.comecar(MATEMATICA);
    const abaB = outraAba();
    vi.advanceTimersByTime(10 * MINUTO);

    service.encerrar();
    avisarOutrasAbas();
    expect(abaB.ativo()).toBe(false);
    expect(abaB.registroPendente()).toBeNull();

    vi.advanceTimersByTime(DURACAO_MS);
    http.expectOne(API_SESSOES).flush({}); // só o registro da aba que encerrou
  });

  it('pausar numa aba pausa a outra', () => {
    service.comecar(MATEMATICA);
    const abaB = outraAba();
    vi.advanceTimersByTime(5 * MINUTO);

    service.pausar();
    avisarOutrasAbas();
    expect(abaB.pausado()).toBe(true);
    expect(abaB.tempoFormatado()).toBe('20:00');
  });
});
