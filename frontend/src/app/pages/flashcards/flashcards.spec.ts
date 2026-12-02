import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { describe, it, expect, beforeEach } from 'vitest';
import { Flashcards } from './flashcards';
import { EstudosService, Materia } from '../../services/estudos.service';
import { Flashcard, RevisaoService } from '../../services/revisao.service';

const filosofia = { id: 2, nome: 'Filosofia', cor: '#DC2626', topicos: [] } as unknown as Materia;
const cartoes: Flashcard[] = [
  { id: 0, materia: 'Filosofia', frente: 'O que é ética?', verso: 'Reflexão sobre a conduta.' },
  { id: 1, materia: 'Filosofia', frente: 'Quem escreveu A República?', verso: 'Platão.' },
];

describe('Flashcards (tela)', () => {
  let bancoDevolve: Flashcard[];

  beforeEach(async () => {
    bancoDevolve = [];
    await TestBed.configureTestingModule({
      imports: [Flashcards],
      providers: [
        provideRouter([]),
        { provide: EstudosService, useValue: { listarMaterias: () => of([filosofia]) } },
        {
          provide: RevisaoService,
          useValue: {
            flashcardsDoBanco: () => of(bancoDevolve),
            gerarFlashcards: () => of({ doBanco: false, itens: cartoes }),
          },
        },
      ],
    }).compileComponents();
  });

  function montar() {
    const fixture = TestBed.createComponent(Flashcards);
    fixture.detectChanges();
    const tela = fixture.componentInstance;
    tela.materiaEscolhida.set(filosofia);
    fixture.detectChanges();
    return { fixture, tela, el: fixture.nativeElement as HTMLElement };
  }

  const botao = (el: HTMLElement, texto: string) =>
    [...el.querySelectorAll('button')].find(b => b.textContent?.includes(texto));

  it('sem banco para a matéria: mostra o aviso e mantém os botões (dá para gerar com a IA)', () => {
    const { fixture, tela, el } = montar();

    tela.praticarComBanco();
    fixture.detectChanges();

    expect(el.querySelector('.msg-erro-app')?.textContent).toContain('Ainda não há banco');
    expect(el.querySelector('#flashcards-materia')).not.toBeNull();
    expect(botao(el, 'Gerar flashcards com IA')).toBeDefined();

    // e o botão funciona: gera e o aviso some
    tela.gerar();
    fixture.detectChanges();
    expect(el.querySelector('.msg-erro-app')).toBeNull();
    expect(el.textContent).toContain('Cartão 1 de 2');
  });

  it('"Parar aqui" no meio da rodada vai para o resumo com o que foi respondido', () => {
    const { fixture, tela, el } = montar();
    tela.gerar();
    tela.virar();
    tela.responder(false); // errou o 1º cartão; ainda falta o 2º
    fixture.detectChanges();

    botao(el, 'Parar aqui')!.click();
    fixture.detectChanges();

    expect(el.querySelector('h2')?.textContent).toContain('Rodada interrompida');
    expect(el.textContent).toContain('Você respondeu 1 de 2 cartões');
    expect(botao(el, 'Revisar o cartão que errei')).toBeDefined();

    // revisar os errados começa uma rodada normal (não "interrompida")
    tela.revisarErrados();
    tela.virar();
    tela.responder(true);
    fixture.detectChanges();
    expect(el.querySelector('h2')?.textContent).toContain('Você acertou todos!');
  });

  it('"Parar aqui" sem responder nenhum cartão volta para a escolha da matéria', () => {
    const { fixture, tela, el } = montar();
    tela.gerar();
    fixture.detectChanges();

    botao(el, 'Parar aqui')!.click();
    fixture.detectChanges();

    expect(el.querySelector('#flashcards-materia')).not.toBeNull();
    expect(el.querySelector('h2')).toBeNull();
  });
});
