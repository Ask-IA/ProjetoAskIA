package com.aski.IA.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.aski.IA.dto.MateriasClassificadasDTO;
import com.aski.IA.dto.QuestoesEstruturadasDTO.QuestaoEstruturadaDTO;
import com.aski.IA.exception.IaIndisponivelException;
import com.aski.IA.model.ProvaModel;
import com.aski.IA.model.ProvaQuestaoModel;
import com.aski.IA.repository.ProvaArquivoRepository;
import com.aski.IA.repository.ProvaQuestaoRepository;
import com.aski.IA.repository.ProvaRepository;
import com.aski.IA.service.EstruturaEnem.Dia;
import com.aski.IA.service.IaService.TrechoQuestao;
import com.aski.IA.service.ProvaPdfLeitor.PdfInvalidoException;
import com.aski.IA.service.ProvaTextoParser.QuestaoExtraida;

/**
 * Transforma o PDF de uma prova recém-enviada em questões, EM SEGUNDO PLANO.
 *
 * Por que em segundo plano: quando várias questões precisam de ajuda da IA, um caderno de 90
 * questões leva mais do que o nginx espera por uma resposta (180 s). O upload responde na hora
 * com a prova em PROCESSANDO, e a tela consulta GET /api/provas/{id} até virar PRONTA ou ERRO.
 *
 * Etapas:
 * 1. texto de cada página (ProvaPdfLeitor) → questões separadas por ProvaTextoParser, sem IA;
 * 2. só as questões que o texto não resolveu vão para a IA estruturar (IaService), em lotes;
 *    se a IA falhar ou não estiver configurada, a questão entra assim mesmo, marcada para o
 *    aluno ler pela imagem da página — nenhuma questão some da prova;
 * 3. a IA também classifica a matéria (História, Física...) — opcional: sem IA, o quiz usa a
 *    questão pela área;
 * 4. o gabarito oficial (se veio) é aplicado — ver GabaritoParser.
 *
 * Se o backend reiniciar no meio, a prova fica em PROCESSANDO e é retomada ao subir
 * (retomarPendentes).
 */
@Service
public class ProvaProcessamentoService {

    private static final Logger log = LoggerFactory.getLogger(ProvaProcessamentoService.class);

    /** Evento publicado por ProvaService ao salvar uma prova nova (e na retomada ao subir). */
    public record ProvaParaProcessar(Long provaId) {
    }

    /** Menos que isso e não é um caderno do ENEM (ou é um PDF escaneado, só imagem). */
    static final int MINIMO_DE_QUESTOES = 5;
    /** Teto de questões por prova que vão para a IA — limita o custo de um PDF muito estranho. */
    private static final int MAXIMO_PARA_IA = 45;
    private static final int LOTE_ESTRUTURAR = 6;
    private static final int LOTE_CLASSIFICAR = 15;
    private static final int TRECHO_PARA_CLASSIFICAR = 500;
    /** Com menos que isso de acerto de números, o gabarito é de outra prova/caderno. */
    static final double COBERTURA_MINIMA_DO_GABARITO = 0.5;

    static final String ALTERNATIVA_EM_IMAGEM = "(alternativa em imagem — veja a página da prova)";

    private static final Pattern CITA_IMAGEM = Pattern.compile(
            "(?iu)\\b(figura|gr[áa]fico|imagem|tabela|mapa|charge|tirinha|infogr[áa]fico|quadro|esquema|"
                    + "ilustra[çc][ãa]o|fotografia|cartum|cartaz|diagrama)\\b");

    private static final Map<String, List<String>> MATERIAS_POR_AREA = Map.of(
            EstruturaEnem.LINGUAGENS, List.of("Português", "Literatura", "Artes", "Educação Física"),
            EstruturaEnem.HUMANAS, List.of("História", "Geografia", "Filosofia", "Sociologia"),
            EstruturaEnem.NATUREZA, List.of("Física", "Química", "Biologia"));

    private final ProvaRepository provaRepository;
    private final ProvaArquivoRepository arquivoRepository;
    private final ProvaQuestaoRepository questaoRepository;
    private final ProvaPdfLeitor leitor;
    private final IaService iaService;
    private final TransactionTemplate transacao;
    private final ApplicationEventPublisher eventos;

    public ProvaProcessamentoService(ProvaRepository provaRepository, ProvaArquivoRepository arquivoRepository,
                                     ProvaQuestaoRepository questaoRepository, ProvaPdfLeitor leitor,
                                     IaService iaService, PlatformTransactionManager gerenciadorDeTransacao,
                                     ApplicationEventPublisher eventos) {
        this.provaRepository = provaRepository;
        this.arquivoRepository = arquivoRepository;
        this.questaoRepository = questaoRepository;
        this.leitor = leitor;
        this.iaService = iaService;
        this.transacao = new TransactionTemplate(gerenciadorDeTransacao);
        this.eventos = eventos;
    }

    /**
     * Roda DEPOIS do commit do upload (senão a thread de fundo poderia não enxergar a prova
     * ainda), numa thread separada (@Async — ver AsyncConfig). fallbackExecution: também roda
     * quando o evento vem de fora de uma transação (retomada ao subir).
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void aoEnviarProva(ProvaParaProcessar evento) {
        processar(evento.provaId());
    }

    /** Provas que ficaram em PROCESSANDO quando o backend parou: processa de novo. */
    @EventListener(ApplicationReadyEvent.class)
    public void retomarPendentes() {
        for (ProvaModel prova : provaRepository.findByStatus(ProvaModel.PROCESSANDO)) {
            if (prova.getTentativasProcessamento() >= MAXIMO_DE_TENTATIVAS) {
                // Já começou e não terminou 2 vezes: provavelmente é o próprio PDF que derruba o
                // backend. Tentar de novo a cada boot derrubaria o servidor em loop.
                falhar(prova.getId(), "O processamento desse PDF foi interrompido mais de uma vez. "
                        + "Confira se o arquivo é o caderno de questões do INEP e envie de novo.");
                continue;
            }
            log.info("Retomando o processamento da prova {} (ficou pendente).", prova.getId());
            eventos.publishEvent(new ProvaParaProcessar(prova.getId()));
        }
    }

    private static final int MAXIMO_DE_TENTATIVAS = 2;
    /** Falhas SEGUIDAS da IA para desistir dela nesta prova (uma resposta malformada isolada não basta). */
    private static final int FALHAS_SEGUIDAS_PARA_DESISTIR_DA_IA = 2;

    /** Uma questão pronta para gravar (antes de virar entidade). */
    private record QuestaoPronta(int numero, String lingua, String area, String materia, String enunciado,
                                 List<String> alternativas, int pagina, boolean dependeImagem, boolean porIa) {
    }

    void processar(Long provaId) {
        ProvaModel prova = transacao.execute(status -> {
            ProvaModel p = provaRepository.findById(provaId).orElse(null);
            if (p == null || !ProvaModel.PROCESSANDO.equals(p.getStatus())) return null;
            p.setTentativasProcessamento(p.getTentativasProcessamento() + 1);
            return p;
        });
        if (prova == null) return;

        try {
            byte[] pdf = arquivoRepository.findById(provaId)
                    .orElseThrow(() -> new IllegalStateException("Arquivo da prova não encontrado."))
                    .getPdf();
            int ano = prova.getAno(); // `prova` está desanexada: só campos simples, nada lazy
            Dia dia = Dia.valueOf(prova.getDia());

            List<QuestaoExtraida> extraidas = ProvaTextoParser.ler(leitor.textoPorPagina(pdf), ano, dia).questoes();
            if (extraidas.size() < MINIMO_DE_QUESTOES) {
                falhar(provaId, "Não encontrei as questões nesse PDF (só " + extraidas.size() + "). Envie o "
                        + "caderno de questões do INEP em PDF com texto — PDF escaneado (só imagem) não é lido.");
                return;
            }

            boolean[] iaDisponivel = {true};
            Map<Integer, QuestaoEstruturadaDTO> daIa = estruturarComIa(extraidas, iaDisponivel);

            List<QuestaoPronta> prontas = new ArrayList<>();
            int porIa = 0;
            int soPelaImagem = 0;
            for (int i = 0; i < extraidas.size(); i++) {
                QuestaoExtraida q = extraidas.get(i);
                String area = EstruturaEnem.area(ano, q.numero());
                String enunciado;
                List<String> alternativas;
                boolean usouIa = false;

                QuestaoEstruturadaDTO ia = daIa.get(i);
                if (ia != null) {
                    enunciado = ia.enunciado().strip();
                    alternativas = ia.alternativas().stream().map(a -> a == null ? "" : a.strip()).toList();
                    usouIa = true;
                    porIa++;
                } else if (q.completa()) {
                    enunciado = q.enunciado();
                    alternativas = q.alternativas();
                } else {
                    // Nem o texto nem a IA separaram: a questão entra com o texto bruto e o aluno
                    // responde olhando a página original.
                    enunciado = q.textoBruto().isBlank() ? "(veja a questão na página " + q.pagina() + " da prova)"
                            : q.textoBruto();
                    alternativas = List.of(ALTERNATIVA_EM_IMAGEM, ALTERNATIVA_EM_IMAGEM, ALTERNATIVA_EM_IMAGEM,
                            ALTERNATIVA_EM_IMAGEM, ALTERNATIVA_EM_IMAGEM);
                    soPelaImagem++;
                }
                alternativas = alternativas.stream().map(a -> a.isBlank() ? ALTERNATIVA_EM_IMAGEM : a).toList();
                boolean imagem = alternativas.contains(ALTERNATIVA_EM_IMAGEM) || CITA_IMAGEM.matcher(enunciado).find();

                prontas.add(new QuestaoPronta(q.numero(), q.linguaEstrangeira(), area,
                        materiaSemIa(area, q.linguaEstrangeira()), enunciado, alternativas, q.pagina(), imagem, usouIa));
            }

            prontas = classificarMaterias(prontas, iaDisponivel);
            salvar(provaId, prontas, porIa, soPelaImagem, extraidas.size());
        } catch (PdfInvalidoException e) {
            falhar(provaId, e.getMessage());
        } catch (Throwable e) {
            // Throwable, não só RuntimeException: um PDF hostil pode causar OutOfMemoryError ou
            // StackOverflowError dentro do PDFBox, e a prova não pode ficar PROCESSANDO para sempre.
            log.error("Erro ao processar a prova {}", provaId, e);
            try {
                falhar(provaId, "Erro inesperado ao processar a prova. Tente enviar de novo.");
            } catch (RuntimeException ignorada) {
                // se nem isso der (ex.: sem memória), a retomada ao subir marca ERRO após 2 tentativas
            }
        }
    }

    // ---------- IA: estruturar o que o texto não resolveu ----------

    private Map<Integer, QuestaoEstruturadaDTO> estruturarComIa(List<QuestaoExtraida> extraidas, boolean[] iaDisponivel) {
        List<TrechoQuestao> pendentes = new ArrayList<>();
        for (int i = 0; i < extraidas.size() && pendentes.size() < MAXIMO_PARA_IA; i++) {
            QuestaoExtraida q = extraidas.get(i);
            if (q.suspeita() && !q.textoBruto().isBlank()) {
                pendentes.add(new TrechoQuestao(i, q.numero(), q.textoBruto()));
            }
        }
        Map<Integer, QuestaoEstruturadaDTO> resultado = new HashMap<>();
        int falhasSeguidas = 0;
        for (int inicio = 0; inicio < pendentes.size() && iaDisponivel[0]; inicio += LOTE_ESTRUTURAR) {
            List<TrechoQuestao> lote = pendentes.subList(inicio, Math.min(inicio + LOTE_ESTRUTURAR, pendentes.size()));
            try {
                for (QuestaoEstruturadaDTO e : iaService.estruturarQuestoes(lote)) {
                    TrechoQuestao original = lote.stream().filter(t -> e != null && e.id() != null && t.id() == e.id())
                            .findFirst().orElse(null);
                    if (original != null && confiavel(e, original.texto())) {
                        resultado.put(original.id(), e);
                    }
                }
                falhasSeguidas = 0;
            } catch (IaIndisponivelException ex) {
                // Sem IA (sem chave, fora do ar, cota): depois de falhas seguidas, não adianta
                // tentar os outros lotes. Uma falha isolada (JSON malformado) só pula este lote.
                log.info("IA falhou ao estruturar questões: {}", ex.getMessage());
                if (++falhasSeguidas >= FALHAS_SEGUIDAS_PARA_DESISTIR_DA_IA) iaDisponivel[0] = false;
            }
        }
        return resultado;
    }

    /**
     * A resposta da IA só é aceita com 5 alternativas, enunciado não vazio e SEM texto a mais que
     * o original (a IA pode transcrever, não escrever questão nova).
     */
    private static boolean confiavel(QuestaoEstruturadaDTO e, String textoOriginal) {
        if (e.enunciado() == null || e.enunciado().isBlank()) return false;
        if (e.alternativas() == null || e.alternativas().size() != 5) return false;
        int tamanhoIa = e.enunciado().length() + e.alternativas().stream().mapToInt(a -> a == null ? 0 : a.length()).sum();
        return tamanhoIa <= textoOriginal.length() * 1.2 + 200;
    }

    // ---------- matéria ----------

    /** O que dá para saber sem IA: Matemática é Matemática; 1–5 são Inglês/Espanhol. */
    private static String materiaSemIa(String area, String lingua) {
        if (EstruturaEnem.INGLES.equals(lingua)) return "Inglês";
        if (EstruturaEnem.ESPANHOL.equals(lingua)) return "Espanhol";
        if (EstruturaEnem.MATEMATICA.equals(area)) return "Matemática";
        return null;
    }

    private List<QuestaoPronta> classificarMaterias(List<QuestaoPronta> prontas, boolean[] iaDisponivel) {
        List<QuestaoPronta> resultado = new ArrayList<>(prontas);
        int falhasSeguidas = 0;
        for (Map.Entry<String, List<String>> area : MATERIAS_POR_AREA.entrySet()) {
            List<TrechoQuestao> trechos = new ArrayList<>();
            for (int i = 0; i < resultado.size(); i++) {
                QuestaoPronta q = resultado.get(i);
                if (q.materia() == null && q.area().equals(area.getKey())) {
                    String texto = q.enunciado().length() > TRECHO_PARA_CLASSIFICAR
                            ? q.enunciado().substring(0, TRECHO_PARA_CLASSIFICAR) : q.enunciado();
                    trechos.add(new TrechoQuestao(i, q.numero(), texto));
                }
            }
            for (int inicio = 0; inicio < trechos.size() && iaDisponivel[0]; inicio += LOTE_CLASSIFICAR) {
                List<TrechoQuestao> lote = trechos.subList(inicio, Math.min(inicio + LOTE_CLASSIFICAR, trechos.size()));
                try {
                    for (MateriasClassificadasDTO.ItemDTO item : iaService.classificarMaterias(lote, area.getValue())) {
                        if (item == null || item.id() == null || item.materia() == null) continue;
                        boolean doLote = lote.stream().anyMatch(t -> t.id() == item.id());
                        String materia = area.getValue().stream()
                                .filter(m -> m.equalsIgnoreCase(item.materia().strip())).findFirst().orElse(null);
                        if (doLote && materia != null) {
                            QuestaoPronta q = resultado.get(item.id());
                            resultado.set(item.id(), new QuestaoPronta(q.numero(), q.lingua(), q.area(), materia,
                                    q.enunciado(), q.alternativas(), q.pagina(), q.dependeImagem(), q.porIa()));
                        }
                    }
                    falhasSeguidas = 0;
                } catch (IaIndisponivelException ex) {
                    log.info("IA falhou ao classificar matérias: {}", ex.getMessage());
                    if (++falhasSeguidas >= FALHAS_SEGUIDAS_PARA_DESISTIR_DA_IA) iaDisponivel[0] = false;
                }
            }
        }
        return resultado;
    }

    // ---------- gravação ----------

    /**
     * Se alguém enviar o gabarito exatamente enquanto esta gravação acontece, a trava otimista
     * (@Version em ProvaModel) faz uma das duas falhar; aqui tentamos de novo — a nova tentativa
     * relê a prova e já aplica o gabarito que chegou.
     */
    private void salvar(Long provaId, List<QuestaoPronta> prontas, int porIa, int soPelaImagem, int encontradas) {
        for (int tentativa = 1; ; tentativa++) {
            try {
                salvarUmaVez(provaId, prontas, porIa, soPelaImagem, encontradas);
                return;
            } catch (ObjectOptimisticLockingFailureException e) {
                if (tentativa >= 3) throw e;
            }
        }
    }

    private void salvarUmaVez(Long provaId, List<QuestaoPronta> prontas, int porIa, int soPelaImagem, int encontradas) {
        transacao.executeWithoutResult(status -> {
            ProvaModel prova = provaRepository.findById(provaId).orElseThrow();
            questaoRepository.apagarDaProva(provaId);

            List<ProvaQuestaoModel> questoes = prontas.stream()
                    .map(q -> new ProvaQuestaoModel(prova, q.numero(), q.lingua(), q.area(), q.materia(), q.enunciado(),
                            q.alternativas(), q.pagina(), q.dependeImagem(), q.porIa()))
                    .toList();

            // O gabarito é lido AQUI (dentro da transação final), e não no início: se alguém
            // enviou o gabarito enquanto a prova processava, ele já entra.
            String avisoGabarito = "sem gabarito oficial — envie o gabarito do INEP para as questões valerem ponto";
            if (prova.getGabaritoTexto() != null && !prova.getGabaritoTexto().isBlank()) {
                Map<String, String> gabarito = GabaritoParser.ler(prova.getGabaritoTexto(), prova.getAno(),
                        Dia.valueOf(prova.getDia()));
                int aplicadas = aplicarGabarito(questoes, gabarito);
                if (aplicadas >= questoes.size() * COBERTURA_MINIMA_DO_GABARITO) {
                    prova.setGabaritoOficial(true);
                    avisoGabarito = "gabarito oficial aplicado em " + aplicadas;
                } else {
                    limparGabarito(questoes);
                    prova.setGabaritoTexto(null);
                    avisoGabarito = "o gabarito enviado não bate com as questões (" + aplicadas + " de " + questoes.size()
                            + ") — confira se é do mesmo dia e caderno e envie de novo";
                }
            }
            questaoRepository.saveAll(questoes);

            StringBuilder mensagem = new StringBuilder(encontradas + " questões encontradas");
            if (porIa > 0) mensagem.append(" · ").append(porIa).append(" separadas com ajuda da IA");
            if (soPelaImagem > 0) mensagem.append(" · ").append(soPelaImagem).append(" só pela imagem da página");
            mensagem.append(" · ").append(avisoGabarito).append('.');

            prova.setTotalQuestoes(questoes.size());
            prova.setStatus(ProvaModel.PRONTA);
            prova.setMensagemStatus(mensagem.toString());
            prova.setProcessadaEm(LocalDateTime.now());
        });
    }

    private void falhar(Long provaId, String motivo) {
        for (int tentativa = 1; ; tentativa++) {
            try {
                transacao.executeWithoutResult(status -> provaRepository.findById(provaId).ifPresent(prova -> {
                    prova.setStatus(ProvaModel.ERRO);
                    prova.setMensagemStatus(motivo);
                    prova.setProcessadaEm(LocalDateTime.now());
                }));
                return;
            } catch (ObjectOptimisticLockingFailureException e) {
                if (tentativa >= 3) throw e;
            }
        }
    }

    /**
     * Aplica o gabarito lido (GabaritoParser) nas questões e devolve em quantas ele bateu.
     * Usado aqui e quando o gabarito chega depois (ProvaService.enviarGabarito).
     */
    static int aplicarGabarito(List<ProvaQuestaoModel> questoes, Map<String, String> gabarito) {
        int aplicadas = 0;
        for (ProvaQuestaoModel q : questoes) {
            String resposta = gabarito.get(GabaritoParser.chave(q.getNumero(), q.getLinguaEstrangeira()));
            if (resposta == null && q.getLinguaEstrangeira() == null) {
                // Questão de língua estrangeira que apareceu uma vez só no caderno: vale o Inglês.
                resposta = gabarito.get(GabaritoParser.chave(q.getNumero(), EstruturaEnem.INGLES));
            }
            if (resposta == null) continue;
            aplicadas++;
            if (GabaritoParser.ANULADA.equals(resposta)) {
                q.setAnulada(true);
                q.setCorreta(null);
            } else {
                q.setAnulada(false);
                q.setCorreta(resposta);
            }
        }
        return aplicadas;
    }

    static void limparGabarito(List<ProvaQuestaoModel> questoes) {
        for (ProvaQuestaoModel q : questoes) {
            q.setCorreta(null);
            q.setAnulada(false);
        }
    }
}
