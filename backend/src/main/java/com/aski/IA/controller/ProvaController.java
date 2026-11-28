package com.aski.IA.controller;

import java.time.Duration;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.multipart.MultipartFile;

import com.aski.IA.dto.ProvaDTO;
import com.aski.IA.dto.QuestaoEnemQuizDTO;
import com.aski.IA.service.ProvaService;

/**
 * Provas reais do ENEM (upload de PDF). Fica em /api/**, então o SessaoInterceptor já barra
 * quem não está logado. Erros saem no formato { "message": ... } (GlobalExceptionHandler):
 * 400 (arquivo não é PDF, ano/dia inválido, gabarito ilegível), 409 (prova já enviada,
 * gabarito já existe), 413 (arquivo grande demais), 429 (limite de envios do dia).
 */
@RestController
@RequestMapping("/api/provas")
public class ProvaController {

    private final ProvaService provaService;

    public ProvaController(ProvaService provaService) {
        this.provaService = provaService;
    }

    /**
     * POST /api/provas (multipart/form-data) — envia o PDF do caderno de UM dia. A resposta
     * volta na hora com status PROCESSANDO; a extração das questões roda em segundo plano
     * (consulte GET /api/provas/{id} até virar PRONTA ou ERRO).
     *
     * @param dia      HUMANAS (1º dia) ou EXATAS (2º dia)
     * @param gabarito PDF do gabarito oficial do INEP do mesmo caderno (opcional)
     * @param gabaritoTexto gabarito colado, ex.: "91 A, 92 C..." (opcional)
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProvaDTO enviar(@SessionAttribute("userId") Long usuarioId,
                           @RequestPart("arquivo") MultipartFile arquivo,
                           @RequestPart(value = "gabarito", required = false) MultipartFile gabarito,
                           @RequestParam(value = "gabaritoTexto", required = false) String gabaritoTexto,
                           @RequestParam("ano") Integer ano,
                           @RequestParam("dia") String dia,
                           @RequestParam(value = "caderno", required = false) String caderno,
                           @RequestParam(value = "fonte", required = false) String fonte) {
        return provaService.enviar(usuarioId, arquivo, gabarito, gabaritoTexto, ano, dia, caderno, fonte);
    }

    /** GET /api/provas — todas as provas enviadas (o banco de provas é compartilhado). */
    @GetMapping
    public List<ProvaDTO> listar(@SessionAttribute("userId") Long usuarioId) {
        return provaService.listar(usuarioId);
    }

    /** GET /api/provas/{id} — usado para acompanhar o processamento. */
    @GetMapping("/{id}")
    public ProvaDTO buscar(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id) {
        return provaService.buscar(usuarioId, id);
    }

    /** POST /api/provas/{id}/gabarito (multipart) — gabarito oficial enviado depois da prova. */
    @PostMapping(value = "/{id}/gabarito", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProvaDTO enviarGabarito(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id,
                                   @RequestPart(value = "gabarito", required = false) MultipartFile gabarito,
                                   @RequestParam(value = "gabaritoTexto", required = false) String gabaritoTexto) {
        return provaService.enviarGabarito(usuarioId, id, gabarito, gabaritoTexto);
    }

    /**
     * GET /api/provas/{id}/paginas/{pagina} — a página original como PNG (gráficos, figuras e
     * tabelas não vêm no texto extraído). Sem "produces" na anotação de propósito: assim um
     * erro ainda sai como JSON pelo GlobalExceptionHandler.
     */
    @GetMapping("/{id}/paginas/{pagina}")
    public ResponseEntity<byte[]> pagina(@PathVariable Long id, @PathVariable int pagina) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(provaService.paginaPng(id, pagina));
    }

    /** DELETE /api/provas/{id} — só quem enviou, e só se a prova ainda não foi usada em simulados. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(@SessionAttribute("userId") Long usuarioId, @PathVariable Long id) {
        provaService.excluir(usuarioId, id);
        return ResponseEntity.noContent().build();
    }

    /**
     * GET /api/provas/questoes/quiz?area=humanas&materia=História — questões reais (com gabarito
     * oficial) para o Quiz. `area` é a área do ENEM; `materia`, o nome da matéria do aluno.
     */
    @GetMapping("/questoes/quiz")
    public List<QuestaoEnemQuizDTO> questoesParaQuiz(@RequestParam String area,
                                                     @RequestParam(required = false) String materia,
                                                     @RequestParam(required = false) Integer quantidade) {
        return provaService.questoesParaQuiz(area, materia, quantidade);
    }
}
