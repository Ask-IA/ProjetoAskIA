package com.aski.IA.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aski.IA.dto.CartaoGeradoDTO;
import com.aski.IA.dto.EvolucaoQuizDTO;
import com.aski.IA.dto.FlashcardBancoDTO;
import com.aski.IA.dto.FlashcardRespostaDTO;
import com.aski.IA.dto.QuestaoBancoDTO;
import com.aski.IA.dto.QuestaoGeradaDTO;
import com.aski.IA.dto.ResultadoGeracaoDTO;
import com.aski.IA.dto.TentativaQuizDTO;
import com.aski.IA.dto.TentativaQuizRequestDTO;
import com.aski.IA.exception.IaIndisponivelException;
import com.aski.IA.model.MateriaModel;
import com.aski.IA.model.TentativaQuizModel;
import com.aski.IA.model.TopicoModel;
import com.aski.IA.model.UserModel;
import com.aski.IA.repository.TentativaQuizRepository;
import com.aski.IA.repository.UserRepository;

/**
 * Flashcards e quiz gerados pela IA, a partir das matérias/tópicos que o próprio aluno já
 * cadastrou (tela Matérias) — não são dados fixos: cada geração é uma chamada nova à IA.
 *
 * Decisão de design: nada da geração por IA é persistido. Cada clique em "Gerar" pede um lote
 * novo, do mesmo jeito que o Ask IA responde pergunta por pergunta.
 *
 * FALLBACK (importante, resolve um problema real): se a chamada à IA falhar por qualquer motivo
 * (sem chave configurada, cota da conta estourada, erro de rede, resposta malformada — tudo isso
 * vira IaIndisponivelException em IaService), caímos automaticamente para o banco de conteúdo
 * curado pela equipe (BancoConteudoService) filtrado pelo nome da matéria, em vez de devolver erro
 * pro aluno. Só propagamos o erro original se o banco também não tiver nada pra essa matéria — aí
 * sim não há o que mostrar. ResultadoGeracaoDTO.doBanco() avisa o frontend qual foi a fonte usada.
 */
@Service
public class RevisaoService {

    /** ENEM = questões reais de provas enviadas (GET /api/provas/questoes/quiz). */
    private static final List<String> ORIGENS_VALIDAS = List.of("IA", "BANCO", "ENEM");

    private final MateriaService materiaService;
    private final IaService iaService;
    private final BancoConteudoService bancoConteudoService;
    private final TentativaQuizRepository tentativaQuizRepository;
    private final UserRepository userRepository;

    public RevisaoService(MateriaService materiaService, IaService iaService,
                          BancoConteudoService bancoConteudoService,
                          TentativaQuizRepository tentativaQuizRepository,
                          UserRepository userRepository) {
        this.materiaService = materiaService;
        this.iaService = iaService;
        this.bancoConteudoService = bancoConteudoService;
        this.tentativaQuizRepository = tentativaQuizRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public ResultadoGeracaoDTO<FlashcardRespostaDTO> gerarFlashcards(Long usuarioId, Long materiaId) {
        MateriaModel materia = materiaService.buscarDoUsuario(usuarioId, materiaId);
        List<String> topicos = topicosParaRevisar(materia);

        try {
            List<CartaoGeradoDTO> cartoes = iaService.gerarFlashcards(materia.getNome(), topicos);
            List<FlashcardRespostaDTO> itens = cartoes.stream()
                    .map(c -> new FlashcardRespostaDTO(materia.getNome(), c.frente(), c.verso()))
                    .toList();
            return new ResultadoGeracaoDTO<>(itens, false);
        } catch (IaIndisponivelException falhaIa) {
            List<FlashcardBancoDTO> doBanco = bancoConteudoService.flashcardsPorMateria(materia.getNome());
            if (doBanco.isEmpty()) throw falhaIa;
            List<FlashcardRespostaDTO> itens = doBanco.stream()
                    .map(f -> new FlashcardRespostaDTO(f.materia(), f.frente(), f.verso()))
                    .toList();
            return new ResultadoGeracaoDTO<>(itens, true);
        }
    }

    @Transactional(readOnly = true)
    public ResultadoGeracaoDTO<QuestaoGeradaDTO> gerarQuiz(Long usuarioId, Long materiaId) {
        MateriaModel materia = materiaService.buscarDoUsuario(usuarioId, materiaId);
        List<String> topicos = nomesDosTopicos(materia);

        try {
            List<QuestaoGeradaDTO> itens = iaService.gerarQuiz(materia.getNome(), topicos);
            return new ResultadoGeracaoDTO<>(itens, false);
        } catch (IaIndisponivelException falhaIa) {
            List<QuestaoBancoDTO> doBanco = bancoConteudoService.questoesPorMateria(materia.getNome());
            if (doBanco.isEmpty()) throw falhaIa;
            List<QuestaoGeradaDTO> itens = doBanco.stream()
                    .map(q -> new QuestaoGeradaDTO(q.enunciado(), q.alternativas(), q.correta(), q.explicacao()))
                    .toList();
            return new ResultadoGeracaoDTO<>(itens, true);
        }
    }

    private List<String> nomesDosTopicos(MateriaModel materia) {
        return materia.getTopicos().stream().map(TopicoModel::getNome).toList();
    }

    /**
     * Tópicos que os flashcards devem cobrir: os PENDENTES, porque é o que o aluno ainda está
     * estudando — revisar o que ele já marcou como concluído gasta a cota com o que já sabe.
     * Se todos estão concluídos (ou a matéria não tem tópico), volta a usar todos: melhor
     * revisar o que já viu do que gerar cartões só pelo nome da matéria.
     *
     * Só os flashcards usam esta regra; o quiz continua com todos os tópicos
     * (nomesDosTopicos) — mudar o quiz é decisão de quem cuida dele.
     */
    static List<String> topicosParaRevisar(MateriaModel materia) {
        List<String> pendentes = materia.getTopicos().stream()
                .filter(t -> !t.isConcluido())
                .map(TopicoModel::getNome)
                .toList();
        return pendentes.isEmpty()
                ? materia.getTopicos().stream().map(TopicoModel::getNome).toList()
                : pendentes;
    }

    // ---------- histórico de tentativas de quiz (evolução real, não só o placar da última) ----------

    /**
     * Registra uma rodada de quiz TERMINADA (acertos, total de questões e tempo gasto) e já
     * devolve a evolução atualizada nessa matéria. Sem isto, a única informação que sobrava
     * sobre o desempenho do aluno era a última rodada jogada — impossível saber se ele está
     * melhorando ou piorando ao longo do tempo.
     */
    @Transactional
    public EvolucaoQuizDTO registrarTentativaQuiz(Long usuarioId, Long materiaId, TentativaQuizRequestDTO dto) {
        MateriaModel materia = materiaService.buscarDoUsuario(usuarioId, materiaId);
        if (dto == null || dto.totalQuestoes() <= 0) {
            throw new IllegalArgumentException("Informe quantas questões o quiz tinha.");
        }
        if (dto.acertos() < 0 || dto.acertos() > dto.totalQuestoes()) {
            throw new IllegalArgumentException("O número de acertos não pode ser maior que o total de questões.");
        }
        if (dto.duracaoSegundos() < 0) {
            throw new IllegalArgumentException("Duração inválida.");
        }
        String origem = dto.origem() == null ? "" : dto.origem().trim().toUpperCase();
        if (!ORIGENS_VALIDAS.contains(origem)) {
            throw new IllegalArgumentException("Origem do quiz inválida.");
        }

        UserModel usuario = userRepository.findById(usuarioId).orElseThrow();
        tentativaQuizRepository.save(new TentativaQuizModel(usuario, materia, materia.getNome(),
                dto.totalQuestoes(), dto.acertos(), dto.duracaoSegundos(), origem));

        return evolucaoQuiz(usuarioId, materiaId);
    }

    /** Histórico + tendência de uma matéria — GET .../revisao/quiz/evolucao. */
    @Transactional(readOnly = true)
    public EvolucaoQuizDTO evolucaoQuiz(Long usuarioId, Long materiaId) {
        materiaService.buscarDoUsuario(usuarioId, materiaId); // garante que a matéria é do usuário
        List<TentativaQuizModel> tentativas = tentativaQuizRepository
                .findTop20ByUsuarioIdAndMateriaIdOrderByCriadaEmDesc(usuarioId, materiaId);
        return montarEvolucao(tentativas);
    }

    static EvolucaoQuizDTO montarEvolucao(List<TentativaQuizModel> tentativasMaisRecentesPrimeiro) {
        List<TentativaQuizDTO> itens = tentativasMaisRecentesPrimeiro.stream()
                .sorted(Comparator.comparing(TentativaQuizModel::getCriadaEm).reversed())
                .map(t -> new TentativaQuizDTO(t.getId(), t.getMateriaNome(), t.getTotalQuestoes(), t.getAcertos(),
                        t.getDuracaoSegundos(), t.getOrigem(), t.getCriadaEm()))
                .toList();
        return new EvolucaoQuizDTO(itens,
                EvolucaoQuizCalculo.percentualMedio(tentativasMaisRecentesPrimeiro),
                EvolucaoQuizCalculo.tendencia(tentativasMaisRecentesPrimeiro));
    }
}
