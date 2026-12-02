import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import {
  AcessibilidadeService, PADRAO, dividirEmPedacos, nomeDoAtributo, normalizar,
} from './acessibilidade.service';

describe('Acessibilidade — funções puras', () => {
  it('monta o nome do atributo igual ao script do index.html', () => {
    expect(nomeDoAtributo('tamanhoTexto')).toBe('data-acess-tamanho-texto');
    expect(nomeDoAtributo('contraste')).toBe('data-acess-contraste');
  });

  it('volta para o padrão quando o salvo está estragado', () => {
    expect(normalizar(null)).toEqual(PADRAO);
    expect(normalizar('texto')).toEqual(PADRAO);
    expect(normalizar({
      tamanhoTexto: 99,            // fora do limite
      espacoLetras: 1.5,           // não é inteiro
      contraste: 'roxo',           // estado que não existe
      cursorGrande: 'sim',         // tipo errado
      opcaoQueSumiu: true,         // chave de versão antiga
    })).toEqual(PADRAO);
  });

  it('aproveita o que é válido', () => {
    const config = normalizar({ tamanhoTexto: 2, contraste: 'escuro', leitorTexto: true });
    expect(config.tamanhoTexto).toBe(2);
    expect(config.contraste).toBe('escuro');
    expect(config.leitorTexto).toBe(true);
    expect(config.libras).toBe(false);
  });

  it('corta texto longo em pedaços curtos sem perder palavras', () => {
    const frase = 'A fotossíntese acontece nos cloroplastos. ';
    const texto = frase.repeat(20).trim();
    const pedacos = dividirEmPedacos(texto);
    expect(pedacos.length).toBeGreaterThan(1);
    pedacos.forEach(p => expect(p.length).toBeLessThanOrEqual(220));
    expect(pedacos.join(' ')).toBe(texto);
  });

  it('corta nos espaços uma frase sem pontuação maior que o limite', () => {
    const texto = Array.from({ length: 80 }, (_, i) => `palavra${i}`).join(' ');
    const pedacos = dividirEmPedacos(texto);
    pedacos.forEach(p => expect(p.length).toBeLessThanOrEqual(220));
    expect(pedacos.join(' ')).toBe(texto);
  });
});

describe('AcessibilidadeService', () => {
  let servico: AcessibilidadeService;
  const raiz = document.documentElement;

  beforeEach(() => {
    localStorage.clear();
    TestBed.resetTestingModule();
    servico = TestBed.inject(AcessibilidadeService);
    servico.restaurarPadrao();
    TestBed.tick();
  });

  it('liga uma opção como atributo no <html> e salva', () => {
    servico.proximo('contraste');
    TestBed.tick();
    expect(raiz.getAttribute('data-acess-contraste')).toBe('escuro');
    expect(JSON.parse(localStorage.getItem('askia-acessibilidade')!)).toEqual({ contraste: 'escuro' });
  });

  it('volta ao padrão removendo o atributo e o que estava salvo', () => {
    servico.alternar('cursorGrande');
    servico.ajustar('tamanhoTexto', 1);
    TestBed.tick();
    expect(raiz.getAttribute('data-acess-cursor-grande')).toBe('sim');
    expect(raiz.getAttribute('data-acess-tamanho-texto')).toBe('1');
    expect(servico.ativas()).toBe(2);

    servico.restaurarPadrao();
    TestBed.tick();
    expect(raiz.hasAttribute('data-acess-cursor-grande')).toBe(false);
    expect(raiz.hasAttribute('data-acess-tamanho-texto')).toBe(false);
    expect(localStorage.getItem('askia-acessibilidade')).toBeNull();
  });

  it('não passa dos limites de tamanho', () => {
    for (let i = 0; i < 10; i++) servico.ajustar('tamanhoTexto', 1);
    expect(servico.config().tamanhoTexto).toBe(4);
    for (let i = 0; i < 10; i++) servico.ajustar('tamanhoTexto', -1);
    expect(servico.config().tamanhoTexto).toBe(0);
  });

  it('dá a volta nos estados de uma opção de ciclo', () => {
    servico.proximo('auxilioLeitura');
    expect(servico.config().auxilioLeitura).toBe('mascara');
    servico.proximo('auxilioLeitura');
    expect(servico.config().auxilioLeitura).toBe('guia');
    servico.proximo('auxilioLeitura');
    expect(servico.config().auxilioLeitura).toBe('nenhum');
  });
});

describe('Acessibilidade — gaveta aberta por botões em lugares diferentes', () => {
  let servico: AcessibilidadeService;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({});
    servico = TestBed.inject(AcessibilidadeService);
  });

  it('abre e fecha pela mesma chamada, e o foco volta para o botão que abriu', () => {
    const doMenu = document.createElement('button');
    const doTopo = document.createElement('button');
    document.body.append(doMenu, doTopo);

    servico.alternarPainel(doTopo);
    expect(servico.painelAberto()).toBe(true);

    doMenu.focus();
    servico.fecharPainel();
    expect(servico.painelAberto()).toBe(false);
    expect(document.activeElement).toBe(doTopo);

    servico.alternarPainel(doMenu);
    servico.alternarPainel(doMenu); // segundo toque no mesmo botão fecha
    expect(servico.painelAberto()).toBe(false);

    doMenu.remove();
    doTopo.remove();
  });

  it('botão que saiu da tela não recebe o foco (e fechar de novo não faz nada)', () => {
    const botao = document.createElement('button');
    document.body.append(botao);
    servico.alternarPainel(botao);
    botao.remove();

    expect(() => servico.fecharPainel()).not.toThrow();
    expect(servico.painelAberto()).toBe(false);
    expect(() => servico.fecharPainel()).not.toThrow();
  });
});
