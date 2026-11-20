package com.aski.IA.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aski.IA.dto.CompetenciaAvaliadaDTO;
import com.aski.IA.dto.CompetenciaCorrigidaDTO;
import com.aski.IA.dto.CorrecaoGeradaDTO;
import com.aski.IA.dto.CorrecaoRedacaoDTO;
import com.aski.IA.dto.CorrigirRedacaoRequestDTO;
import com.aski.IA.dto.CotaDTO;
import com.aski.IA.dto.RedacaoReferenciaDTO;
import com.aski.IA.dto.RedacaoReferenciaRequestDTO;
import com.aski.IA.exception.IaIndisponivelException;
import com.aski.IA.exception.LimiteDiarioExcedidoException;
import com.aski.IA.exception.RecursoNaoEncontradoException;
import com.aski.IA.exception.RedacaoJaCorrigidaException;
import com.aski.IA.model.CompetenciaRedacao;
import com.aski.IA.model.RedacaoModel;
import com.aski.IA.model.RedacaoReferenciaModel;
import com.aski.IA.model.UserModel;
import com.aski.IA.repository.RedacaoReferenciaRepository;
import com.aski.IA.repository.RedacaoRepository;
import com.aski.IA.repository.UserRepository;
import org.springframework.data.domain.PageRequest;

/**
 * Corretor de redação no modelo do ENEM (5 competências, 0 a 1000).
 *
 * Decisões de escopo (versão 2 — ver versão 1 no histórico do git para o raciocínio original):
 * - Cada correção que DEU CERTO é GRAVADA (tb_redacoes), com as 5 competências já conferidas.
 *   Isso dá histórico ao aluno (GET /historico) e permite impedir o reenvio EXATO da mesma
 *   redação (ver `bloquearReenvio` abaixo) — sem isso, um aluno insatisfeito com a nota podia
 *   simplesmente mandar a MESMA redação de novo esperando um resultado melhor por variação do
 *   modelo, o que destrói a credibilidade do número mostrado.
 * - Limite próprio, separado da cota de perguntas do Ask IA: corrigir redação é a chamada
 *   mais cara do app (texto longo entrando e saindo). O contador fica EM MEMÓRIA e volta a
 *   zero quando o backend reinicia — aceitável para o TCC; se virar problema, vira consulta
 *   em tb_redacoes (já teria os dados, bastaria contar por dia em vez de manter o mapa).
 * - Só conta a correção que DEU CERTO: se a IA falhar, o aluno não perde a tentativa.
 * - Tudo que dá para validar sem IA é validado ANTES de chamar a IA (tamanho mínimo e máximo,
 *   e agora também o reenvio idêntico), para não pagar chamada de API por um pedido que seria
 *   recusado de qualquer jeito.
 * - A nota total é somada AQUI, e cada nota é conferida (só 0, 40, 80, 120, 160 ou 200):
 *   o número exibido ao aluno nunca é um número que a IA "inventou".
 * - Consistência entre tentativas: IaService chama o modelo numa temperatura mais baixa para
 *   redação, e — quando existe pelo menos uma redação-modelo de fonte oficial cadastrada
 *   (tb_redacoes_referencia, ver enviarReferencia) — manda uma delas como âncora de calibração.
 *   Nenhuma das duas coisas GARANTE nota idêntica sempre (o modelo continua sendo um modelo de
 *   IA), mas reduz bastante a variação que motivou esta mudança.
 */
@Service
public class RedacaoService {

    private static final int TAMANHO_MAXIMO_TEMA = 300;
    private static final int TAMANHO_MINIMO_TEMA = 5;
    private static final int TAMANHO_MAXIMO_TEXTO = 5000;
    /** Aproximação de "até 7 linhas" da folha do ENEM, que já zera a redação. */
    private static final int MINIMO_DE_PALAVRAS = 80;
    /** Quantas correções o histórico (GET /historico) devolve de uma vez. */
    private static final int TAMANHO_DO_HISTORICO = 20;

    private static final Map<Integer, String> NOMES = Map.of(
            1, "Domínio da norma padrão",
            2, "Compreensão do tema e repertório",
            3, "Argumentação e organização das ideias",
            4, "Coesão do texto",
            5, "Proposta de intervenção");

    private final IaService iaService;
    private final RedacaoRepository redacaoRepository;
    private final RedacaoReferenciaRepository redacaoReferenciaRepository;
    private final UserRepository userRepository;
    private final int limiteDiario;
    private final ZoneId fuso;

    /** usuário → (dia, quantas correções deram certo nesse dia). */
    private final Map<Long, UsoDoDia> usoPorUsuario = new ConcurrentHashMap<>();

    public RedacaoService(IaService iaService,
                          RedacaoRepository redacaoRepository,
                          RedacaoReferenciaRepository redacaoReferenciaRepository,
                          UserRepository userRepository,
                          @Value("${app.redacao.limite-diario:3}") int limiteDiario,
                          @Value("${app.ia.fuso:America/Sao_Paulo}") String fuso) {
        this.iaService = iaService;
        this.redacaoRepository = redacaoRepository;
        this.redacaoReferenciaRepository = redacaoReferenciaRepository;
        this.userRepository = userRepository;
        this.limiteDiario = limiteDiario;
        this.fuso = ZoneId.of(fuso);
    }

    public CotaDTO cota(Long usuarioId) {
        int usadas = usadasHoje(usuarioId);
        return new CotaDTO(limiteDiario, usadas, Math.max(limiteDiario - usadas, 0));
    }

    @Transactional
    public CorrecaoRedacaoDTO corrigir(Long usuarioId, CorrigirRedacaoRequestDTO dto) {
        // 1) Validação barata, antes de qualquer chamada paga.
        String tema = dto == null || dto.tema() == null ? "" : dto.tema().trim();
        String texto = dto == null || dto.texto() == null ? "" : dto.texto().trim();

        if (tema.length() < TAMANHO_MINIMO_TEMA) {
            throw new IllegalArgumentException("O tema precisa ter pelo menos " + TAMANHO_MINIMO_TEMA
                    + " caracteres.");
        }
        if (tema.length() > TAMANHO_MAXIMO_TEMA) {
            throw new IllegalArgumentException("O tema passou de " + TAMANHO_MAXIMO_TEMA + " caracteres.");
        }
        if (texto.length() > TAMANHO_MAXIMO_TEXTO) {
            throw new IllegalArgumentException("A redação passou de " + TAMANHO_MAXIMO_TEXTO
                    + " caracteres, bem mais que as 30 linhas da folha do ENEM.");
        }
        int palavras = contarPalavras(texto);
        if (palavras < MINIMO_DE_PALAVRAS) {
            throw new IllegalArgumentException("Sua redação tem " + palavras + " palavras. No ENEM, texto com até "
                    + "7 linhas recebe nota zero — escreva pelo menos umas " + MINIMO_DE_PALAVRAS
                    + " palavras antes de corrigir.");
        }

        // 2) Mesma redação (tema + texto) que esse aluno já corrigiu antes? Bloqueia ANTES de
        //    chamar a IA — reenviar o idêntico em busca de sorte não deve nem gastar cota.
        String hash = hashDe(tema, texto);
        if (redacaoRepository.existsByUsuarioIdAndHashTexto(usuarioId, hash)) {
            throw new RedacaoJaCorrigidaException("Você já corrigiu esta redação exatamente assim — veja o "
                    + "resultado no seu histórico. Para corrigir de novo, ajuste o texto (mesmo que um "
                    + "trecho pequeno).");
        }

        // 3) Limite do dia, também antes de chamar a IA.
        if (usadasHoje(usuarioId) >= limiteDiario) {
            throw new LimiteDiarioExcedidoException("Você já usou as " + limiteDiario
                    + " correções de redação de hoje. Elas voltam à meia-noite.");
        }

        // 4) IA. Se falhar, IaIndisponivelException sobe (503) e a tentativa NÃO é contada.
        String referencia = redacaoReferenciaRepository.escolherAleatoria()
                .map(RedacaoService::paraTextoDeCalibracao)
                .orElse(null);
        CorrecaoGeradaDTO bruta = iaService.corrigirRedacao(tema, texto, referencia);
        List<CompetenciaCorrigidaDTO> competencias = conferir(bruta);
        int total = competencias.stream().mapToInt(CompetenciaCorrigidaDTO::nota).sum();

        // 5) Só agora conta a correção — ela deu certo — e grava no histórico.
        int usadas = registrarUso(usuarioId);
        UserModel usuario = userRepository.findById(usuarioId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado."));
        RedacaoModel salva = redacaoRepository.save(new RedacaoModel(usuario, tema, texto, hash, total,
                textoOuNulo(bruta.comentarioGeral()), textoOuNulo(bruta.motivoNotaZero()),
                paraEmbeddable(competencias)));

        return new CorrecaoRedacaoDTO(salva.getId(), total, competencias, salva.getComentarioGeral(),
                salva.getMotivoNotaZero(), Math.max(limiteDiario - usadas, 0), salva.getCriadaEm());
    }

    /** Últimas correções do aluno, mais recente primeiro — GET /api/redacao/historico. */
    @Transactional(readOnly = true)
    public List<CorrecaoRedacaoDTO> historico(Long usuarioId) {
        return redacaoRepository.findByUsuarioIdOrderByCriadaEmDesc(usuarioId, PageRequest.of(0, TAMANHO_DO_HISTORICO))
                .stream()
                .map(r -> new CorrecaoRedacaoDTO(r.getId(), r.getNotaTotal(),
                        r.getCompetencias().stream()
                                .map(c -> new CompetenciaCorrigidaDTO(c.getNumero(), c.getNome(), c.getNota(),
                                        c.getComentario(), c.getComoMelhorar()))
                                .toList(),
                        r.getComentarioGeral(), r.getMotivoNotaZero(), -1, r.getCriadaEm()))
                .toList();
    }

    // ---------- redações-modelo de fonte oficial (calibração) ----------

    /**
     * Upload de uma redação-modelo (ex.: redação nota 1000 de uma prova real do ENEM) com as
     * notas oficiais, para calibrar as próximas correções (ver IaService.corrigirRedacao).
     * As 5 notas vêm separadas e o TOTAL é sempre somado aqui — nunca aceito de fora pronto.
     */
    @Transactional
    public RedacaoReferenciaDTO enviarReferencia(Long usuarioId, RedacaoReferenciaRequestDTO dto) {
        if (dto == null) throw new IllegalArgumentException("Envie os dados da redação-modelo.");
        String tema = exigirTexto(dto.tema(), "Informe o tema da redação-modelo.", TAMANHO_MAXIMO_TEMA);
        String redacaoModelo = dto.redacaoModelo() == null ? "" : dto.redacaoModelo().trim();
        String fonte = exigirTexto(dto.fonte(), "Informe a fonte (ex.: \"ENEM 2023 - redação nota 1000, "
                + "divulgada pelo INEP\").", 150);

        if (contarPalavras(redacaoModelo) < MINIMO_DE_PALAVRAS) {
            throw new IllegalArgumentException("A redação-modelo precisa ter pelo menos "
                    + MINIMO_DE_PALAVRAS + " palavras — cole o texto completo, não um resumo.");
        }
        int c1 = notaOficialValida(dto.notaC1());
        int c2 = notaOficialValida(dto.notaC2());
        int c3 = notaOficialValida(dto.notaC3());
        int c4 = notaOficialValida(dto.notaC4());
        int c5 = notaOficialValida(dto.notaC5());

        UserModel usuario = userRepository.findById(usuarioId).orElse(null);
        String textoMotivador = dto.textoMotivador() == null || dto.textoMotivador().isBlank()
                ? null : dto.textoMotivador().trim();

        RedacaoReferenciaModel salva = redacaoReferenciaRepository.save(new RedacaoReferenciaModel(
                tema, textoMotivador, redacaoModelo, c1, c2, c3, c4, c5, fonte, dto.ano(), usuario));

        return new RedacaoReferenciaDTO(salva.getId(), salva.getTema(), salva.getNotaTotal(),
                salva.getFonte(), salva.getAno(), salva.getCriadaEm());
    }

    /** Lista de transparência — nunca mostra o texto completo nem quem enviou. */
    @Transactional(readOnly = true)
    public List<RedacaoReferenciaDTO> listarReferencias() {
        return redacaoReferenciaRepository.findByOrderByCriadaEmDesc(PageRequest.of(0, 50)).stream()
                .map(r -> new RedacaoReferenciaDTO(r.getId(), r.getTema(), r.getNotaTotal(), r.getFonte(),
                        r.getAno(), r.getCriadaEm()))
                .toList();
    }

    private static String paraTextoDeCalibracao(RedacaoReferenciaModel r) {
        return "Tema: " + r.getTema() + "\n\nTexto:\n" + r.getRedacaoModelo()
                + "\n\nNotas oficiais — C1: " + r.getNotaC1() + ", C2: " + r.getNotaC2() + ", C3: " + r.getNotaC3()
                + ", C4: " + r.getNotaC4() + ", C5: " + r.getNotaC5() + " (total: " + r.getNotaTotal() + ")";
    }

    /** Mesma escala válida de uma competência (0, 40, ..., 200), mas EXIGE o valor exato —
     *  isto é dado oficial, não uma estimativa da IA para arredondar. */
    private static int notaOficialValida(int nota) {
        if (nota < 0 || nota > 200 || nota % 40 != 0) {
            throw new IllegalArgumentException("Cada nota de competência deve ser 0, 40, 80, 120, 160 ou 200.");
        }
        return nota;
    }

    private static String exigirTexto(String valor, String mensagemSeVazio, int tamanhoMaximo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException(mensagemSeVazio);
        }
        String aparado = valor.trim();
        if (aparado.length() > tamanhoMaximo) {
            throw new IllegalArgumentException("Passou de " + tamanhoMaximo + " caracteres.");
        }
        return aparado;
    }

    // ---------- conferência do que a IA devolveu ----------

    /**
     * Garante exatamente as competências 1 a 5, cada nota em {0, 40, ..., 200} (arredonda para o
     * valor válido mais próximo) e zera tudo quando a IA apontou motivo de nota zero.
     */
    private List<CompetenciaCorrigidaDTO> conferir(CorrecaoGeradaDTO bruta) {
        Map<Integer, CompetenciaAvaliadaDTO> porNumero = new HashMap<>();
        for (CompetenciaAvaliadaDTO c : bruta.competencias()) {
            // numero/nota vêm como Integer (não int): um JSON sem o campo fica null em vez de
            // virar 0 em silêncio e a redação sair com uma competência zerada sem motivo.
            if (c != null && c.numero() != null && c.nota() != null
                    && c.numero() >= 1 && c.numero() <= 5) {
                porNumero.putIfAbsent(c.numero(), c);
            }
        }
        if (porNumero.size() != 5) {
            throw new IaIndisponivelException("A IA devolveu a correção incompleta. Tente novamente.");
        }

        boolean zerada = textoOuNulo(bruta.motivoNotaZero()) != null;
        List<CompetenciaCorrigidaDTO> resultado = new ArrayList<>();
        for (int numero = 1; numero <= 5; numero++) {
            CompetenciaAvaliadaDTO c = porNumero.get(numero);
            int nota = zerada ? 0 : notaValida(c.nota());
            resultado.add(new CompetenciaCorrigidaDTO(numero, NOMES.get(numero), nota,
                    textoOuNulo(c.comentario()), textoOuNulo(c.comoMelhorar())));
        }
        return resultado;
    }

    /** 0 a 200, de 40 em 40 — a escala oficial de cada competência. */
    private int notaValida(int nota) {
        int limitada = Math.max(0, Math.min(200, nota));
        return (int) Math.round(limitada / 40.0) * 40;
    }

    private static List<CompetenciaRedacao> paraEmbeddable(List<CompetenciaCorrigidaDTO> competencias) {
        return competencias.stream()
                .map(c -> new CompetenciaRedacao(c.numero(), c.nome(), c.nota(), c.comentario(), c.comoMelhorar()))
                .toList();
    }

    // ---------- contador em memória (cota diária) ----------

    private record UsoDoDia(LocalDate dia, int usadas) {
    }

    private int usadasHoje(Long usuarioId) {
        UsoDoDia uso = usoPorUsuario.get(usuarioId);
        return uso != null && uso.dia().equals(hoje()) ? uso.usadas() : 0;
    }

    private int registrarUso(Long usuarioId) {
        LocalDate hoje = hoje();
        UsoDoDia novo = usoPorUsuario.compute(usuarioId, (id, atual) ->
                atual != null && atual.dia().equals(hoje)
                        ? new UsoDoDia(hoje, atual.usadas() + 1)
                        : new UsoDoDia(hoje, 1));
        return novo.usadas();
    }

    private LocalDate hoje() {
        return LocalDate.now(fuso);
    }

    // ---------- auxiliares ----------

    private static int contarPalavras(String texto) {
        String limpo = texto.trim();
        return limpo.isEmpty() ? 0 : limpo.split("\\s+").length;
    }

    private static String textoOuNulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    /** SHA-256 de tema + texto (minúsculas, espaços normalizados) — identifica "a mesma redação"
     *  mesmo com diferenças triviais de espaçamento, mas muda com QUALQUER edição real. */
    private static String hashDe(String tema, String texto) {
        String normalizado = (tema.toLowerCase() + "\u0000" + texto.toLowerCase())
                .replaceAll("\\s+", " ")
                .trim();
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha256.digest(normalizado.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 é garantido por toda JVM (java.security.MessageDigest) — nunca deveria
            // cair aqui; se cair, é melhor falhar alto do que silenciosamente não bloquear reenvio.
            throw new IllegalStateException("SHA-256 indisponível nesta JVM.", e);
        }
    }
}
