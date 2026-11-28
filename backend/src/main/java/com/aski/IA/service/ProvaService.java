package com.aski.IA.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.aski.IA.dto.ProvaDTO;
import com.aski.IA.dto.ProvaDTO.AreaDaProvaDTO;
import com.aski.IA.dto.QuestaoEnemQuizDTO;
import com.aski.IA.exception.ConflitoException;
import com.aski.IA.exception.LimiteDiarioExcedidoException;
import com.aski.IA.exception.RecursoNaoEncontradoException;
import com.aski.IA.model.ProvaArquivoModel;
import com.aski.IA.model.ProvaModel;
import com.aski.IA.model.ProvaQuestaoModel;
import com.aski.IA.model.UserModel;
import com.aski.IA.repository.ProvaArquivoRepository;
import com.aski.IA.repository.ProvaQuestaoRepository;
import com.aski.IA.repository.ProvaRepository;
import com.aski.IA.repository.SimuladoRepository;
import com.aski.IA.repository.UserRepository;
import com.aski.IA.service.EstruturaEnem.Dia;
import com.aski.IA.service.ProvaPdfLeitor.PdfInvalidoException;
import com.aski.IA.service.ProvaProcessamentoService.ProvaParaProcessar;

/**
 * Provas reais do ENEM enviadas pelos alunos: upload do PDF, lista compartilhada, gabarito
 * oficial, imagem das páginas e as questões que alimentam o Quiz.
 *
 * Decisões:
 * - QUALQUER aluno logado pode enviar (o banco de provas é de todos), com limite de envios por
 *   dia por pessoa (cada prova pode gastar chamadas de IA no processamento).
 * - Validação barata ANTES de guardar: é PDF de verdade (assinatura %PDF, não a extensão),
 *   tamanho, número de páginas, e o mesmo arquivo (SHA-256) não entra duas vezes.
 * - O processamento pesado (texto, IA, gabarito) roda em segundo plano depois do commit —
 *   ver ProvaProcessamentoService.
 * - Gabarito só oficial (PDF do INEP ou colado). Sem gabarito a prova fica disponível para
 *   leitura, mas as questões não valem ponto nem entram no quiz até alguém enviar o gabarito.
 */
@Service
public class ProvaService {

    static final long TAMANHO_MAXIMO_PROVA = 40L * 1024 * 1024;
    static final long TAMANHO_MAXIMO_GABARITO = 5L * 1024 * 1024;
    static final int MAXIMO_DE_PAGINAS = 80;
    /** Gabarito do INEP tem 1 ou 2 páginas; o teto evita PDF de gabarito com milhares de páginas. */
    static final int MAXIMO_DE_PAGINAS_GABARITO = 10;
    static final int MAXIMO_TEXTO_GABARITO = 20_000;
    /** Um gabarito de um dia tem 90 respostas; menos que isso lido é sinal de arquivo errado. */
    static final int MINIMO_RESPOSTAS_NO_GABARITO = 10;
    private static final int QUESTOES_NO_QUIZ = 10;
    private static final int MAXIMO_NO_QUIZ = 20;
    private static final Pattern DIACRITICOS = Pattern.compile("\\p{M}");

    private final ProvaRepository provaRepository;
    private final ProvaArquivoRepository arquivoRepository;
    private final ProvaQuestaoRepository questaoRepository;
    private final SimuladoRepository simuladoRepository;
    private final UserRepository userRepository;
    private final ProvaPdfLeitor leitor;
    private final ApplicationEventPublisher eventos;
    private final int limitePor24h;

    public ProvaService(ProvaRepository provaRepository, ProvaArquivoRepository arquivoRepository,
                        ProvaQuestaoRepository questaoRepository, SimuladoRepository simuladoRepository,
                        UserRepository userRepository, ProvaPdfLeitor leitor, ApplicationEventPublisher eventos,
                        @Value("${app.provas.limite-diario:5}") int limitePor24h) {
        this.provaRepository = provaRepository;
        this.arquivoRepository = arquivoRepository;
        this.questaoRepository = questaoRepository;
        this.simuladoRepository = simuladoRepository;
        this.userRepository = userRepository;
        this.leitor = leitor;
        this.eventos = eventos;
        this.limitePor24h = limitePor24h;
    }

    // ---------- upload ----------

    @Transactional
    public ProvaDTO enviar(Long usuarioId, MultipartFile arquivo, MultipartFile gabaritoPdf, String gabaritoTexto,
                           Integer ano, String dia, String caderno, String fonte) {
        // 1) Campos.
        Dia diaDaProva = diaValido(dia);
        int anoDaProva = anoValido(ano);
        String cadernoLimpo = textoOpcional(caderno, 60, "O nome do caderno");
        String fonteLimpa = textoOpcional(fonte, 150, "A fonte");
        if (fonteLimpa == null) fonteLimpa = "INEP — ENEM " + anoDaProva;

        // 2) Limite de envios (antes de ler o arquivo inteiro).
        if (provaRepository.countByEnviadoPorIdAndCriadaEmAfter(usuarioId, LocalDateTime.now().minusHours(24)) >= limitePor24h) {
            throw new LimiteDiarioExcedidoException("Você já enviou " + limitePor24h
                    + " provas nas últimas 24 horas. Tente de novo mais tarde.");
        }

        // 3) O arquivo é mesmo um PDF, do tamanho certo, e ainda não está no banco?
        byte[] pdf = lerPdf(arquivo, TAMANHO_MAXIMO_PROVA, "da prova");
        String hash = sha256(pdf);
        Optional<ProvaModel> existente = provaRepository.findByHashArquivo(hash);
        if (existente.isPresent()) {
            ProvaModel p = existente.get();
            if (!ProvaModel.ERRO.equals(p.getStatus())) {
                throw new ConflitoException("Essa prova já foi enviada (" + descrever(p) + ") — ela já está na lista.");
            }
            // A tentativa anterior deu erro (não tem questões nem simulados): dá lugar à nova.
            provaRepository.delete(p);
            provaRepository.flush();
        }
        int paginas = paginasDe(pdf);
        if (paginas > MAXIMO_DE_PAGINAS) {
            throw new IllegalArgumentException("Esse PDF tem " + paginas + " páginas. Um caderno do ENEM tem cerca de "
                    + "30 — envie só o caderno de UM dia.");
        }

        // 4) Gabarito (opcional), conferido já aqui para o aluno saber na hora se está ilegível.
        String gabarito = lerGabarito(gabaritoPdf, gabaritoTexto, anoDaProva, diaDaProva);

        // 5) Grava e manda processar em segundo plano (depois do commit).
        UserModel usuario = userRepository.findById(usuarioId).orElse(null);
        String nome = arquivo.getOriginalFilename() == null || arquivo.getOriginalFilename().isBlank()
                ? "prova.pdf" : arquivo.getOriginalFilename().strip();
        if (nome.length() > 255) nome = nome.substring(nome.length() - 255);

        ProvaModel prova = provaRepository.save(new ProvaModel(anoDaProva, diaDaProva.name(), cadernoLimpo, fonteLimpa,
                nome, hash, paginas, gabarito, usuario));
        arquivoRepository.save(new ProvaArquivoModel(prova.getId(), pdf));
        eventos.publishEvent(new ProvaParaProcessar(prova.getId()));

        return paraDTO(prova, usuarioId, Map.of());
    }

    // ---------- consulta ----------

    @Transactional(readOnly = true)
    public List<ProvaDTO> listar(Long usuarioId) {
        Map<Long, List<AreaDaProvaDTO>> areas = resumoPorArea();
        return provaRepository.findAllByOrderByAnoDescDiaAscCriadaEmDesc().stream()
                .map(p -> paraDTO(p, usuarioId, areas))
                .toList();
    }

    @Transactional(readOnly = true)
    public ProvaDTO buscar(Long usuarioId, Long provaId) {
        return paraDTO(prova(provaId), usuarioId, resumoPorArea());
    }

    // ---------- gabarito enviado depois ----------

    /**
     * Qualquer aluno pode enviar o gabarito de uma prova que ainda não tem. Depois que ela tem,
     * só quem enviou a prova pode TROCAR (ex.: mandou o gabarito de outra cor de caderno) — assim
     * um gabarito errado não fica travado para sempre, e ninguém de fora "corrige" o que já vale.
     * Simulados já entregues mantêm a correção feita na hora da entrega.
     */
    @Transactional
    public ProvaDTO enviarGabarito(Long usuarioId, Long provaId, MultipartFile gabaritoPdf, String gabaritoTexto) {
        ProvaModel prova = prova(provaId);
        boolean doDono = prova.getEnviadoPor() != null && prova.getEnviadoPor().getId().equals(usuarioId);
        if (prova.isGabaritoOficial() && !doDono) {
            throw new ConflitoException("Essa prova já tem gabarito oficial. Só quem enviou a prova pode trocá-lo.");
        }
        if (ProvaModel.ERRO.equals(prova.getStatus())) {
            throw new IllegalArgumentException("Essa prova não foi processada — envie o PDF da prova de novo.");
        }
        Dia dia = Dia.valueOf(prova.getDia());
        String gabarito = lerGabarito(gabaritoPdf, gabaritoTexto, prova.getAno(), dia);
        if (gabarito == null) {
            throw new IllegalArgumentException("Envie o PDF do gabarito ou cole o gabarito no campo de texto.");
        }

        if (ProvaModel.PROCESSANDO.equals(prova.getStatus())) {
            // O processamento lê o gabarito no fim (ProvaProcessamentoService.salvar).
            prova.setGabaritoTexto(gabarito);
            return paraDTO(prova, usuarioId, resumoPorArea());
        }

        List<ProvaQuestaoModel> questoes = questaoRepository.findByProvaIdOrderByNumeroAscLinguaEstrangeiraAsc(provaId);
        // Troca de gabarito: questões que o novo não cobre voltam a ficar sem resposta.
        ProvaProcessamentoService.limparGabarito(questoes);
        int aplicadas = ProvaProcessamentoService.aplicarGabarito(questoes,
                GabaritoParser.ler(gabarito, prova.getAno(), dia));
        if (aplicadas < questoes.size() * ProvaProcessamentoService.COBERTURA_MINIMA_DO_GABARITO) {
            // Não grava nada: a transação inteira volta atrás com a exceção.
            throw new IllegalArgumentException("Esse gabarito não bate com as questões da prova (" + aplicadas + " de "
                    + questoes.size() + "). Confira se é do mesmo dia e do mesmo caderno (cor).");
        }
        prova.setGabaritoTexto(gabarito);
        prova.setGabaritoOficial(true);
        prova.setMensagemStatus(prova.getTotalQuestoes() + " questões · gabarito oficial aplicado em " + aplicadas + ".");
        return paraDTO(prova, usuarioId, resumoPorArea());
    }

    // ---------- página como imagem ----------

    /**
     * SEM @Transactional de propósito: cada leitura no banco é curta, e o desenho da página (que
     * pode levar segundos) roda fora de transação, sem segurar uma conexão do pool.
     */
    public byte[] paginaPng(Long provaId, int pagina) {
        ProvaModel prova = prova(provaId);
        if (pagina < 1 || pagina > prova.getTotalPaginas()) {
            throw new IllegalArgumentException("Página " + pagina + " não existe nessa prova.");
        }
        byte[] pdf = arquivoRepository.findById(provaId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Arquivo da prova não encontrado."))
                .getPdf();
        try {
            return leitor.paginaComoPng("prova-" + provaId, pdf, pagina);
        } catch (PdfInvalidoException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    // ---------- exclusão ----------

    /**
     * Só quem enviou, e só prova com ERRO. Uma prova PRONTA é do banco compartilhado (outros
     * alunos podem estar usando no quiz), e liberar excluir e reenviar deixaria burlar o limite
     * de envios por dia — cada envio pode gastar chamadas de IA.
     */
    @Transactional
    public void excluir(Long usuarioId, Long provaId) {
        ProvaModel prova = prova(provaId);
        if (prova.getEnviadoPor() == null || !prova.getEnviadoPor().getId().equals(usuarioId)) {
            throw new IllegalArgumentException("Só quem enviou a prova pode excluí-la.");
        }
        if (!ProvaModel.ERRO.equals(prova.getStatus())) {
            throw new ConflitoException("Só dá para excluir prova que deu erro. Prova pronta fica no banco de todos — "
                    + "se o gabarito estiver errado, envie o certo em \"Trocar gabarito\".");
        }
        if (simuladoRepository.existsByProvaId(provaId)) {
            throw new ConflitoException("Essa prova já foi usada em simulados e não pode mais ser excluída.");
        }
        provaRepository.delete(prova); // arquivo e questões saem junto (ON DELETE CASCADE)
        leitor.esquecer("prova-" + provaId);
    }

    // ---------- questões para o Quiz ----------

    /**
     * Questões reais do ENEM para o quiz de uma matéria. `area` vem do frontend (areas.ts deduz a
     * área pelo nome da matéria). Ordem de preferência: questões classificadas com ESSA matéria;
     * se não houver, questões da área sem matéria classificada. Nunca questões de OUTRA matéria
     * (um quiz de História não recebe questão de Geografia).
     */
    @Transactional(readOnly = true)
    public List<QuestaoEnemQuizDTO> questoesParaQuiz(String area, String materia, Integer quantidade) {
        String areaLimpa = area == null ? "" : area.strip().toLowerCase();
        if (!List.of(EstruturaEnem.LINGUAGENS, EstruturaEnem.HUMANAS, EstruturaEnem.NATUREZA, EstruturaEnem.MATEMATICA)
                .contains(areaLimpa)) {
            throw new IllegalArgumentException("Área inválida.");
        }
        int n = quantidade == null ? QUESTOES_NO_QUIZ : Math.max(1, Math.min(MAXIMO_NO_QUIZ, quantidade));

        List<ProvaQuestaoModel> daArea = questaoRepository.validasDaArea(areaLimpa);
        String chave = normalizar(materia);
        List<ProvaQuestaoModel> escolhidas = new ArrayList<>(chave.isEmpty() ? daArea
                : daArea.stream().filter(q -> normalizar(q.getMateria()).equals(chave)).toList());
        if (escolhidas.isEmpty() && !chave.isEmpty()) {
            escolhidas = new ArrayList<>(daArea.stream().filter(q -> q.getMateria() == null).toList());
        }
        Collections.shuffle(escolhidas);
        return escolhidas.stream().limit(n).map(this::paraQuiz).toList();
    }

    private QuestaoEnemQuizDTO paraQuiz(ProvaQuestaoModel q) {
        ProvaModel p = q.getProva();
        String fonte = "ENEM " + p.getAno() + " · questão " + q.getNumero()
                + (q.getLinguaEstrangeira() == null ? "" : " (" + nomeLingua(q.getLinguaEstrangeira()) + ")");
        String explicacao = "Questão " + q.getNumero() + " do " + descrever(p) + ". Gabarito oficial do INEP: "
                + q.getCorreta() + ".";
        return new QuestaoEnemQuizDTO(q.getEnunciado(), q.alternativas(), "ABCDE".indexOf(q.getCorreta()), explicacao,
                fonte, urlDaPagina(p.getId(), q.getPagina()), q.isDependeImagem());
    }

    // ---------- auxiliares usados também por SimuladoService ----------

    /** "ENEM 2023 · 1º dia (Humanas) · Caderno 1 - Azul" */
    static String descrever(ProvaModel p) {
        String dia = "HUMANAS".equals(p.getDia()) ? "1º dia (Humanas)" : "2º dia (Exatas)";
        return "ENEM " + p.getAno() + " · " + dia + (p.getCaderno() == null ? "" : " · " + p.getCaderno());
    }

    static String urlDaPagina(Long provaId, int pagina) {
        return "/api/provas/" + provaId + "/paginas/" + pagina;
    }

    static String nomeLingua(String lingua) {
        return EstruturaEnem.INGLES.equals(lingua) ? "Inglês" : "Espanhol";
    }

    ProvaModel prova(Long provaId) {
        return provaRepository.findById(provaId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Prova não encontrada."));
    }

    // ---------- conversões e validações ----------

    private ProvaDTO paraDTO(ProvaModel p, Long usuarioId, Map<Long, List<AreaDaProvaDTO>> areas) {
        List<AreaDaProvaDTO> daProva = areas.getOrDefault(p.getId(), List.of());
        int comGabarito = daProva.stream().mapToInt(AreaDaProvaDTO::comGabarito).sum();
        boolean minha = p.getEnviadoPor() != null && p.getEnviadoPor().getId().equals(usuarioId);
        return new ProvaDTO(p.getId(), p.getAno(), p.getDia(), p.getCaderno(), p.getFonte(), p.getNomeArquivo(),
                p.getStatus(), p.getMensagemStatus(), p.getTotalPaginas(), p.getTotalQuestoes(), comGabarito,
                p.isGabaritoOficial(), daProva, minha, p.getCriadaEm(), p.getProcessadaEm());
    }

    private Map<Long, List<AreaDaProvaDTO>> resumoPorArea() {
        Map<Long, List<AreaDaProvaDTO>> porProva = new HashMap<>();
        List<String> ordem = List.of(EstruturaEnem.LINGUAGENS, EstruturaEnem.HUMANAS, EstruturaEnem.NATUREZA,
                EstruturaEnem.MATEMATICA);
        for (Object[] linha : questaoRepository.resumoPorProvaEArea()) {
            Long provaId = (Long) linha[0];
            porProva.computeIfAbsent(provaId, k -> new ArrayList<>()).add(new AreaDaProvaDTO((String) linha[1],
                    ((Number) linha[2]).intValue(), linha[3] == null ? 0 : ((Number) linha[3]).intValue()));
        }
        porProva.values().forEach(lista -> lista.sort((a, b) -> ordem.indexOf(a.area()) - ordem.indexOf(b.area())));
        return porProva;
    }

    private static Dia diaValido(String dia) {
        String d = dia == null ? "" : dia.strip().toUpperCase();
        return switch (d) {
            case "HUMANAS", "1" -> Dia.HUMANAS;
            case "EXATAS", "2" -> Dia.EXATAS;
            default -> throw new IllegalArgumentException("Informe se é a prova de Humanas (1º dia) ou de Exatas (2º dia).");
        };
    }

    private static int anoValido(Integer ano) {
        int atual = Year.now().getValue();
        if (ano == null || ano < EstruturaEnem.PRIMEIRO_ANO || ano > atual) {
            throw new IllegalArgumentException("Informe o ano da prova (de " + EstruturaEnem.PRIMEIRO_ANO + " a " + atual + ").");
        }
        return ano;
    }

    private static String textoOpcional(String valor, int maximo, String nomeDoCampo) {
        if (valor == null || valor.isBlank()) return null;
        String limpo = valor.strip();
        if (limpo.length() > maximo) {
            throw new IllegalArgumentException(nomeDoCampo + " passou de " + maximo + " caracteres.");
        }
        return limpo;
    }

    /** Lê o upload e confere a assinatura "%PDF-" — a extensão e o content-type vêm do navegador. */
    private static byte[] lerPdf(MultipartFile arquivo, long tamanhoMaximo, String deQue) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Envie o arquivo PDF " + deQue + ".");
        }
        if (arquivo.getSize() > tamanhoMaximo) {
            throw new IllegalArgumentException("O PDF " + deQue + " passou de " + (tamanhoMaximo / (1024 * 1024)) + " MB.");
        }
        byte[] bytes;
        try {
            bytes = arquivo.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Não consegui ler o arquivo " + deQue + ". Tente enviar de novo.");
        }
        if (bytes.length < 5 || !new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
            throw new IllegalArgumentException("O arquivo " + deQue + " não é um PDF.");
        }
        return bytes;
    }

    private int paginasDe(byte[] pdf) {
        try {
            return leitor.contarPaginas(pdf);
        } catch (PdfInvalidoException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    /**
     * Junta o texto do PDF do gabarito (se veio) com o texto colado (se veio) e confere se dá
     * para ler respostas suficientes. null = nenhum gabarito enviado.
     */
    private String lerGabarito(MultipartFile gabaritoPdf, String gabaritoTexto, int ano, Dia dia) {
        StringBuilder texto = new StringBuilder();
        if (gabaritoPdf != null && !gabaritoPdf.isEmpty()) {
            byte[] pdf = lerPdf(gabaritoPdf, TAMANHO_MAXIMO_GABARITO, "do gabarito");
            if (paginasDe(pdf) > MAXIMO_DE_PAGINAS_GABARITO) {
                throw new IllegalArgumentException("O PDF do gabarito tem páginas demais — envie só o gabarito do dia.");
            }
            try {
                texto.append(String.join("\n", leitor.textoPorPagina(pdf)));
            } catch (PdfInvalidoException e) {
                throw new IllegalArgumentException("Gabarito: " + e.getMessage());
            }
        }
        if (gabaritoTexto != null && !gabaritoTexto.isBlank()) {
            texto.append('\n').append(gabaritoTexto.strip());
        }
        if (texto.isEmpty() || texto.toString().isBlank()) return null;
        if (texto.length() > MAXIMO_TEXTO_GABARITO) {
            throw new IllegalArgumentException("O gabarito está grande demais — envie só o gabarito do dia da prova.");
        }
        Map<String, String> lido = GabaritoParser.ler(texto.toString(), ano, dia);
        int lidas = lido.size();
        if (lidas >= MINIMO_RESPOSTAS_NO_GABARITO && !GabaritoParser.pareceGabaritoReal(lido)) {
            throw new IllegalArgumentException("Esse gabarito não parece o oficial: as letras estão concentradas demais "
                    + "(num gabarito do ENEM cada letra aparece em cerca de 20% das questões).");
        }
        if (lidas < MINIMO_RESPOSTAS_NO_GABARITO) {
            throw new IllegalArgumentException("Não consegui ler o gabarito (só " + lidas + " respostas). Use o PDF de "
                    + "gabarito do INEP do mesmo dia, ou cole no formato \"" + EstruturaEnem.primeiraQuestao(dia)
                    + " A, " + (EstruturaEnem.primeiraQuestao(dia) + 1) + " C, ...\".");
        }
        return texto.toString().strip();
    }

    private static String normalizar(String texto) {
        if (texto == null) return "";
        return DIACRITICOS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("").toLowerCase().strip();
    }

    private static String sha256(byte[] dados) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(dados);
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível nesta JVM.", e);
        }
    }
}
