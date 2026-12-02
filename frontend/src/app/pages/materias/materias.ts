// src/app/pages/materias/materias.ts
//
// Matérias, tópicos e o Temporizador de Estudos.
// Estado em signals: o app é zoneless. Sem isso, a lista só aparecia depois de
// um clique qualquer, e o temporizador ficaria parado em 25:00 na tela mesmo
// contando por baixo dos panos (o setInterval não avisa o Angular sozinho).
//
// Mudanças de 24/09:
// - cor da matéria = cor da ÁREA do ENEM, sempre com o nome da área escrito;
// - remover tópico tem "Desfazer" por 10 s (toque acidental é comum no celular);
// - quando o temporizador termina, oferece registrar a sessão no Cronograma.
//   Antes os 25 minutos se perdiam e o aluno tinha de digitar de novo lá.
//
// Mudanças de 01/12:
// - o temporizador saiu desta tela e foi para o TemporizadorService. Antes, sair
//   de Matérias (por exemplo, para tirar uma dúvida no Ask IA) parava a contagem
//   e perdia os minutos. Esta tela agora só mostra e comanda o serviço;
// - "Zerar" virou "Encerrar": registra o tempo estudado no Cronograma, com
//   "Desfazer" por 10 s (o aviso aparece no layout, em qualquer tela). O rótulo
//   "Encerrar e salvar" diz a consequência — sem pop-up de confirmação, porque
//   a ação é de rotina e tem "Desfazer";
// - cada tópico tem "Tirar dúvida", que abre o Ask IA com a pergunta pronta.
//   Matérias deixa de ser uma lista solta e vira a porta de entrada do produto.

import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { EstudosService, Materia, Topico } from '../../services/estudos.service';
import { AreaEnem, NOME_AREA, SUGESTOES_MATERIA, areaDaMateria, classeArea } from '../../core/areas';
import { Icone } from '../../shared/icone';
import { ConfirmacaoService } from '../../shared/confirmacao/confirmacao.service';
import { PRAZO_DESFAZER_MS, TemporizadorService } from '../../services/temporizador.service';

interface RemocaoPendente {
  materiaId: number;
  topico: Topico;
}

@Component({
  selector: 'app-materias',
  standalone: true,
  imports: [FormsModule, RouterLink, Icone],
  templateUrl: './materias.html',
  styleUrl: './materias.css',
  host: { class: 'pagina' },
})
export class Materias implements OnInit, OnDestroy {
  private estudos = inject(EstudosService);
  protected temporizador = inject(TemporizadorService);
  private confirmacao = inject(ConfirmacaoService);

  readonly classeArea = classeArea;
  readonly sugestoesMateria = SUGESTOES_MATERIA;

  materias = signal<Materia[]>([]);
  selecionada = signal<Materia | null>(null);
  carregando = signal(true);
  erro = signal('');

  // campos dos formulários (signals porque são limpos dentro de um subscribe)
  novaMateria = signal('');
  novoTopico = signal('');

  removendo = signal<RemocaoPendente | null>(null);
  private temporizadorRemocao?: ReturnType<typeof setTimeout>;

  readonly topicosVisiveis = computed(() => {
    const pendente = this.removendo();
    return (this.selecionada()?.topicos ?? []).filter(t => t.id !== pendente?.topico.id);
  });

  ngOnInit(): void {
    this.carregar();
  }

  ngOnDestroy(): void {
    // O temporizador NÃO para aqui: ele vive no TemporizadorService.
    this.confirmarRemocao(); // saiu da tela com um "Desfazer" aberto: a remoção vale
  }

  area(materia: Materia): AreaEnem | null {
    return areaDaMateria(materia.nome);
  }

  nomeArea(materia: Materia): string {
    const area = this.area(materia);
    return area ? NOME_AREA[area] : 'Área não identificada';
  }

  carregar(manterSelecao = false): void {
    const idSelecionada = this.selecionada()?.id;
    this.erro.set('');

    this.estudos.listarMaterias().subscribe({
      next: lista => {
        this.materias.set(lista);
        this.selecionada.set(
          manterSelecao
            ? lista.find(m => m.id === idSelecionada) ?? lista[0] ?? null
            : lista[0] ?? null
        );
        this.carregando.set(false);
      },
      error: () => {
        this.carregando.set(false);
        this.erro.set('Não foi possível carregar suas matérias.');
      },
    });
  }

  selecionar(materia: Materia): void {
    this.selecionada.set(materia);
  }

  adicionarMateria(): void {
    const nome = this.novaMateria().trim();
    if (!nome) return;
    this.estudos.adicionarMateria(nome).subscribe({
      next: () => {
        this.novaMateria.set('');
        this.carregar(true);
      },
      error: () => this.erro.set('Não foi possível cadastrar a matéria.'),
    });
  }

  async removerMateria(materia: Materia): Promise<void> {
    // Única confirmação de Matérias: é a única ação daqui que não tem "Desfazer".
    const confirmou = await this.confirmacao.perguntar({
      titulo: `Remover "${materia.nome}"?`,
      texto: 'Isso apaga todos os tópicos, sessões de estudo e metas do cronograma dessa matéria. Não dá para desfazer.',
      confirmar: 'Remover matéria',
      destrutiva: true,
    });
    if (!confirmou) return;

    this.estudos.removerMateria(materia.id).subscribe({
      next: () => {
        if (this.selecionada()?.id === materia.id) this.selecionada.set(null);
        this.temporizador.materiaRemovida(materia.id);
        this.carregar(true);
      },
      error: () => this.erro.set('Não foi possível remover a matéria.'),
    });
  }

  adicionarTopico(): void {
    const nome = this.novoTopico().trim();
    const materia = this.selecionada();
    if (!nome || !materia) return;

    this.estudos.adicionarTopico(materia.id, nome).subscribe({
      next: () => {
        this.novoTopico.set('');
        this.carregar(true);
      },
      error: () => this.erro.set('Não foi possível adicionar o tópico.'),
    });
  }

  alternarTopico(topicoId: number): void {
    const materia = this.selecionada();
    if (!materia) return;
    this.estudos.alternarTopico(materia.id, topicoId).subscribe({
      next: () => this.carregar(true),
      error: () => this.erro.set('Não foi possível atualizar o tópico.'),
    });
  }

  /** Pergunta já escrita no Ask IA (o Ask IA lê ?pergunta= ao abrir). */
  perguntaSobre(topico: Topico, materia: Materia): string {
    return `Me explique ${topico.nome} (${materia.nome}) com um exemplo, como cai no ENEM.`;
  }

  // ----- Remover com "Desfazer" -----

  removerTopico(topico: Topico): void {
    const materia = this.selecionada();
    if (!materia) return;
    this.confirmarRemocao(); // se já havia outra pendente, ela vale agora
    this.removendo.set({ materiaId: materia.id, topico });
    this.temporizadorRemocao = setTimeout(() => this.confirmarRemocao(), PRAZO_DESFAZER_MS);
  }

  desfazerRemocao(): void {
    clearTimeout(this.temporizadorRemocao);
    this.removendo.set(null);
  }

  private confirmarRemocao(): void {
    const pendente = this.removendo();
    if (!pendente) return;
    clearTimeout(this.temporizadorRemocao);
    this.removendo.set(null);
    this.estudos.removerTopico(pendente.materiaId, pendente.topico.id).subscribe({
      next: () => this.carregar(true),
      error: () => this.erro.set('Não foi possível remover o tópico.'),
    });
  }
}
