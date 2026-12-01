package com.aski.IA.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aski.IA.dto.EntregarSimuladoRequestDTO;
import com.aski.IA.dto.IniciarSimuladoRequestDTO;
import com.aski.IA.dto.QuestaoSimuladoDTO;
import com.aski.IA.dto.ResultadoSimuladoDTO;
import com.aski.IA.dto.ResultadoSimuladoDTO.AcertoAreaDTO;
import com.aski.IA.dto.ResultadoSimuladoDTO.ItemResultadoDTO;
import com.aski.IA.dto.SimuladoDTO;
import com.aski.IA.dto.SimuladoResumoDTO;
import com.aski.IA.exception.RecursoNaoEncontradoException;
import com.aski.IA.model.ProvaModel;
import com.aski.IA.model.ProvaQuestaoModel;
import com.aski.IA.model.SimuladoModel;
import com.aski.IA.model.SimuladoQuestao;
import com.aski.IA.model.UserModel;
import com.aski.IA.repository.ProvaQuestaoRepository;
import com.aski.IA.repository.SimuladoRepository;
import com.aski.IA.repository.UserRepository;
import com.aski.IA.service.CorrecaoSimulado.QuestaoGabarito;
import com.aski.IA.service.EstruturaEnem.Dia;

/**
 * Simulado com prova real do ENEM: o dia inteiro (tempo oficial) ou uma área só (3 min por
 * questão). Quem tem tempo adicional no ENEM pode pedir o acréscimo (EstruturaEnem).
 *
 * Decisões:
 * - O gabarito NUNCA vai para o navegador antes da entrega (QuestaoSimuladoDTO não tem o campo).
 * - O tempo é do SERVIDOR: começa ao criar o simulado e termina ao entregar. Recarregar a
 *   página retoma o mesmo simulado com o relógio certo (GET /em-andamento).
 * - Um simulado em andamento por aluno: começar outro marca o anterior como ABANDONADO (não
 *   entra nas métricas).
 * - Entregar depois do tempo é aceito (o aluno não perde o que fez), mas fica registrado como
 *   fora do tempo. Entregar duas vezes devolve a mesma correção (clique duplo, rede instável).
 * - Tempo adicional NÃO tem coluna própria: o acréscimo entra em `limiteSegundos`, e
 *   comTempoAdicional() descobre depois comparando com o limite padrão. Uma coluna nova
 *   exigiria rodar SQL à mão em todo banco que já existe — com ddl-auto=validate, o backend
 *   nem subiria onde ninguém rodou.
 */
@Service
public class SimuladoService {

    private final ProvaService provaService;
    private final ProvaQuestaoRepository questaoRepository;
    private final SimuladoRepository simuladoRepository;
    private final UserRepository userRepository;

    public SimuladoService(ProvaService provaService, ProvaQuestaoRepository questaoRepository,
                           SimuladoRepository simuladoRepository, UserRepository userRepository) {
        this.provaService = provaService;
        this.questaoRepository = questaoRepository;
        this.simuladoRepository = simuladoRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public SimuladoDTO iniciar(Long usuarioId, IniciarSimuladoRequestDTO dto) {
        if (dto == null || dto.provaId() == null) throw new IllegalArgumentException("Escolha uma prova.");
        ProvaModel prova = provaService.prova(dto.provaId());
        if (!ProvaModel.PRONTA.equals(prova.getStatus())) {
            throw new IllegalArgumentException("Essa prova ainda não está pronta para simulado.");
        }

        String escopo = dto.escopo() == null || dto.escopo().isBlank() ? SimuladoModel.ESCOPO_DIA : dto.escopo().strip();
        escopo = escopo.equalsIgnoreCase(SimuladoModel.ESCOPO_DIA) ? SimuladoModel.ESCOPO_DIA : escopo.toLowerCase();
        final String escopoFinal = escopo;

        List<ProvaQuestaoModel> todas = questaoRepository.findByProvaIdOrderByNumeroAscLinguaEstrangeiraAsc(prova.getId());
        List<ProvaQuestaoModel> doEscopo = todas.stream()
                .filter(q -> escopoFinal.equals(SimuladoModel.ESCOPO_DIA) || q.getArea().equals(escopoFinal))
                .toList();
        if (doEscopo.isEmpty()) {
            throw new IllegalArgumentException("Essa prova não tem questões de " + EstruturaEnem.nomeArea(escopoFinal) + ".");
        }

        // Língua estrangeira: o aluno faz as 5 de UMA língua (como no ENEM), não as 10.
        String lingua = null;
        boolean temLingua = doEscopo.stream().anyMatch(q -> q.getLinguaEstrangeira() != null);
        if (temLingua) {
            String pedida = dto.lingua() == null ? EstruturaEnem.INGLES : dto.lingua().strip().toUpperCase();
            if (!pedida.equals(EstruturaEnem.INGLES) && !pedida.equals(EstruturaEnem.ESPANHOL)) {
                throw new IllegalArgumentException("Língua estrangeira inválida: escolha Inglês ou Espanhol.");
            }
            final String p = pedida;
            boolean existe = doEscopo.stream().anyMatch(q -> p.equals(q.getLinguaEstrangeira()));
            lingua = existe ? pedida : doEscopo.stream().map(ProvaQuestaoModel::getLinguaEstrangeira)
                    .filter(l -> l != null).findFirst().orElse(null);
        }
        final String linguaFinal = lingua;
        List<ProvaQuestaoModel> escolhidas = doEscopo.stream()
                .filter(q -> q.getLinguaEstrangeira() == null || q.getLinguaEstrangeira().equals(linguaFinal))
                .toList();

        boolean diaInteiro = escopo.equals(SimuladoModel.ESCOPO_DIA);
        int limite = limitePadrao(diaInteiro, prova, escolhidas.size());
        if (Boolean.TRUE.equals(dto.tempoAdicional())) {
            limite += EstruturaEnem.tempoAdicionalSegundos(diaInteiro, escolhidas.size());
        }

        for (SimuladoModel anterior : simuladoRepository.findByUsuarioIdAndStatus(usuarioId, SimuladoModel.EM_ANDAMENTO)) {
            anterior.setStatus(SimuladoModel.ABANDONADO);
        }

        List<SimuladoQuestao> itens = new ArrayList<>();
        for (int i = 0; i < escolhidas.size(); i++) {
            ProvaQuestaoModel q = escolhidas.get(i);
            itens.add(new SimuladoQuestao(q.getId(), i, q.getArea(), null, null));
        }
        UserModel usuario = userRepository.findById(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado."));
        SimuladoModel simulado = simuladoRepository.save(new SimuladoModel(usuario, prova, escopo, lingua, limite, itens));
        return paraDTO(simulado, porId(escolhidas));
    }

    /** O simulado que o aluno deixou aberto (para retomar), se houver. */
    @Transactional(readOnly = true)
    public Optional<SimuladoDTO> emAndamento(Long usuarioId) {
        return simuladoRepository.findFirstByUsuarioIdAndStatusOrderByIniciadoEmDesc(usuarioId, SimuladoModel.EM_ANDAMENTO)
                .map(s -> paraDTO(s, questoesDe(s)));
    }

    @Transactional(readOnly = true)
    public SimuladoDTO buscar(Long usuarioId, Long simuladoId) {
        SimuladoModel s = doUsuario(usuarioId, simuladoId);
        if (!SimuladoModel.EM_ANDAMENTO.equals(s.getStatus())) {
            throw new IllegalArgumentException("Esse simulado não está mais em andamento.");
        }
        return paraDTO(s, questoesDe(s));
    }

    @Transactional
    public ResultadoSimuladoDTO entregar(Long usuarioId, Long simuladoId, EntregarSimuladoRequestDTO dto) {
        SimuladoModel s = doUsuario(usuarioId, simuladoId);
        if (SimuladoModel.ENTREGUE.equals(s.getStatus())) return paraResultado(s, questoesDe(s));
        if (SimuladoModel.ABANDONADO.equals(s.getStatus())) {
            throw new IllegalArgumentException("Esse simulado foi substituído por outro e não pode mais ser entregue.");
        }

        Map<Long, ProvaQuestaoModel> questoes = questoesDe(s);
        List<QuestaoGabarito> gabarito = new ArrayList<>();
        for (SimuladoQuestao item : s.getQuestoes()) {
            ProvaQuestaoModel q = questoes.get(item.getQuestaoId());
            gabarito.add(new QuestaoGabarito(item.getQuestaoId(), q == null ? 0 : q.getNumero(), item.getArea(),
                    q == null ? null : q.getCorreta(), q != null && q.isAnulada()));
        }
        Map<Long, String> respostas = dto == null || dto.respostas() == null ? Map.of() : dto.respostas();
        CorrecaoSimulado.Resultado r = CorrecaoSimulado.corrigir(gabarito, respostas);

        Map<Long, CorrecaoSimulado.ItemCorrigido> corrigidos = r.itens().stream()
                .collect(Collectors.toMap(CorrecaoSimulado.ItemCorrigido::questaoId, Function.identity()));
        for (SimuladoQuestao item : s.getQuestoes()) {
            CorrecaoSimulado.ItemCorrigido c = corrigidos.get(item.getQuestaoId());
            item.setResposta(c.resposta());
            item.setAcertou(c.acertou());
        }
        LocalDateTime agora = LocalDateTime.now();
        s.setEntregueEm(agora);
        s.setDuracaoSegundos((int) Math.max(0, Duration.between(s.getIniciadoEm(), agora).getSeconds()));
        s.setAcertos(r.acertos());
        s.setValidas(r.validas());
        s.setStatus(SimuladoModel.ENTREGUE);
        return paraResultado(s, questoes);
    }

    @Transactional(readOnly = true)
    public ResultadoSimuladoDTO resultado(Long usuarioId, Long simuladoId) {
        SimuladoModel s = doUsuario(usuarioId, simuladoId);
        if (!SimuladoModel.ENTREGUE.equals(s.getStatus())) {
            throw new IllegalArgumentException("Esse simulado ainda não foi entregue.");
        }
        return paraResultado(s, questoesDe(s));
    }

    @Transactional
    public void abandonar(Long usuarioId, Long simuladoId) {
        SimuladoModel s = doUsuario(usuarioId, simuladoId);
        if (SimuladoModel.EM_ANDAMENTO.equals(s.getStatus())) s.setStatus(SimuladoModel.ABANDONADO);
    }

    @Transactional(readOnly = true)
    public List<SimuladoResumoDTO> historico(Long usuarioId) {
        return simuladoRepository.findByUsuarioIdAndStatusOrderByEntregueEmDesc(usuarioId, SimuladoModel.ENTREGUE).stream()
                .limit(30)
                .map(s -> new SimuladoResumoDTO(s.getId(), descrever(s), s.getEscopo(), valor(s.getAcertos()),
                        valor(s.getValidas()), s.getTotalQuestoes(), valor(s.getDuracaoSegundos()), s.getLimiteSegundos(),
                        comTempoAdicional(s), s.getEntregueEm()))
                .toList();
    }

    // ---------- usados também por MetricasService ----------

    /** "ENEM 2023 · 2º dia (Exatas) · Matemática" */
    static String descrever(SimuladoModel s) {
        String base = ProvaService.descrever(s.getProva());
        if (SimuladoModel.ESCOPO_DIA.equals(s.getEscopo())) return base;
        return base + " · " + EstruturaEnem.nomeArea(s.getEscopo());
    }

    /** Limite sem tempo adicional: o oficial do dia, ou 3 min por questão numa área só. */
    static int limitePadrao(boolean diaInteiro, ProvaModel prova, int quantidadeQuestoes) {
        return diaInteiro
                ? EstruturaEnem.duracaoOficialSegundos(prova.getAno(), Dia.valueOf(prova.getDia()))
                : EstruturaEnem.duracaoPorQuestoesSegundos(quantidadeQuestoes);
    }

    /** O simulado foi feito com tempo adicional? (o limite gravado passa do padrão) */
    static boolean comTempoAdicional(SimuladoModel s) {
        boolean diaInteiro = SimuladoModel.ESCOPO_DIA.equals(s.getEscopo());
        return s.getLimiteSegundos() > limitePadrao(diaInteiro, s.getProva(), s.getTotalQuestoes());
    }

    /** Acertos e válidas por área, a partir do que ficou gravado na entrega. */
    static List<CorrecaoSimulado.AcertoArea> acertosPorArea(SimuladoModel s) {
        Map<String, int[]> porArea = new LinkedHashMap<>();
        for (SimuladoQuestao item : s.getQuestoes()) {
            int[] n = porArea.computeIfAbsent(item.getArea(), a -> new int[2]);
            if (item.getAcertou() != null) {
                n[1]++;
                if (item.getAcertou()) n[0]++;
            }
        }
        List<CorrecaoSimulado.AcertoArea> lista = new ArrayList<>();
        porArea.forEach((area, n) -> lista.add(new CorrecaoSimulado.AcertoArea(area, n[0], n[1])));
        return lista;
    }

    // ---------- auxiliares ----------

    private SimuladoModel doUsuario(Long usuarioId, Long simuladoId) {
        return simuladoRepository.findById(simuladoId)
                .filter(s -> s.getUsuario().getId().equals(usuarioId))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Simulado não encontrado."));
    }

    private Map<Long, ProvaQuestaoModel> questoesDe(SimuladoModel s) {
        List<Long> ids = s.getQuestoes().stream().map(SimuladoQuestao::getQuestaoId).toList();
        return porId(questaoRepository.findAllById(ids));
    }

    private static Map<Long, ProvaQuestaoModel> porId(List<ProvaQuestaoModel> questoes) {
        Map<Long, ProvaQuestaoModel> mapa = new HashMap<>();
        for (ProvaQuestaoModel q : questoes) mapa.put(q.getId(), q);
        return mapa;
    }

    private SimuladoDTO paraDTO(SimuladoModel s, Map<Long, ProvaQuestaoModel> questoes) {
        Long provaId = s.getProva().getId();
        List<QuestaoSimuladoDTO> lista = new ArrayList<>();
        for (SimuladoQuestao item : s.getQuestoes()) {
            ProvaQuestaoModel q = questoes.get(item.getQuestaoId());
            if (q == null) continue;
            lista.add(new QuestaoSimuladoDTO(q.getId(), q.getNumero(), q.getArea(), q.getLinguaEstrangeira(),
                    q.getEnunciado(), q.alternativas(), q.getPagina(), ProvaService.urlDaPagina(provaId, q.getPagina()),
                    q.isDependeImagem(), q.valida()));
        }
        return new SimuladoDTO(s.getId(), provaId, descrever(s), s.getEscopo(), s.getLingua(), s.getStatus(),
                s.getIniciadoEm(), s.getLimiteSegundos(), comTempoAdicional(s), s.restanteSegundos(LocalDateTime.now()),
                lista);
    }

    private ResultadoSimuladoDTO paraResultado(SimuladoModel s, Map<Long, ProvaQuestaoModel> questoes) {
        Long provaId = s.getProva().getId();
        List<ItemResultadoDTO> itens = new ArrayList<>();
        int respondidas = 0;
        for (SimuladoQuestao item : s.getQuestoes()) {
            ProvaQuestaoModel q = questoes.get(item.getQuestaoId());
            if (item.getResposta() != null) respondidas++;
            if (q == null) continue;
            itens.add(new ItemResultadoDTO(q.getId(), q.getNumero(), q.getArea(), q.getLinguaEstrangeira(),
                    q.getEnunciado(), q.alternativas(), item.getResposta(), q.getCorreta(), q.isAnulada(),
                    item.getAcertou(), ProvaService.urlDaPagina(provaId, q.getPagina())));
        }
        List<AcertoAreaDTO> porArea = acertosPorArea(s).stream()
                .map(a -> new AcertoAreaDTO(a.area(), a.acertos(), a.validas())).toList();
        int duracao = valor(s.getDuracaoSegundos());
        return new ResultadoSimuladoDTO(s.getId(), provaId, descrever(s), s.getEscopo(), valor(s.getAcertos()),
                valor(s.getValidas()), respondidas, s.getTotalQuestoes(), duracao, s.getLimiteSegundos(),
                comTempoAdicional(s), duracao <= s.getLimiteSegundos(), s.getEntregueEm(), porArea, itens);
    }

    private static int valor(Integer n) {
        return n == null ? 0 : n;
    }
}
