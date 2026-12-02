import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { ConfirmacaoService } from './confirmacao.service';

describe('ConfirmacaoService', () => {
  let servico: ConfirmacaoService;
  const pergunta = { titulo: 'Excluir esta prova?', texto: 'Não dá para desfazer.', confirmar: 'Excluir prova', destrutiva: true };

  beforeEach(() => {
    TestBed.configureTestingModule({});
    servico = TestBed.inject(ConfirmacaoService);
  });

  it('confirmar responde true e fecha a pergunta', async () => {
    const resposta = servico.perguntar(pergunta);
    expect(servico.aberta()?.confirmar).toBe('Excluir prova');
    servico.responder(true);
    expect(await resposta).toBe(true);
    expect(servico.aberta()).toBeNull();
  });

  it('cancelar (Esc, troca de tela, tempo esgotado) responde false', async () => {
    const resposta = servico.perguntar(pergunta);
    servico.cancelar();
    expect(await resposta).toBe(false);
  });

  it('uma pergunta nova responde "não" à anterior, que não fica esperando para sempre', async () => {
    const primeira = servico.perguntar(pergunta);
    const segunda = servico.perguntar({ ...pergunta, confirmar: 'Entregar', destrutiva: false });
    expect(await primeira).toBe(false);
    expect(servico.aberta()?.confirmar).toBe('Entregar');
    servico.responder(true);
    expect(await segunda).toBe(true);
  });

  it('responder sem pergunta aberta não faz nada', () => {
    expect(() => servico.responder(true)).not.toThrow();
    expect(servico.aberta()).toBeNull();
  });
});
