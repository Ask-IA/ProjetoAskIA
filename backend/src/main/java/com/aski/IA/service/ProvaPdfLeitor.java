package com.aski.IA.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * Tudo que mexe no PDF em si (Apache PDFBox): contar páginas, tirar o texto de cada página e
 * desenhar UMA página como imagem PNG.
 *
 * A imagem existe porque o texto extraído perde gráficos, figuras, mapas e tabelas — que no
 * ENEM são muitas vezes o centro da questão. Em vez de fingir que o texto basta, o simulado e o
 * quiz mostram a página original. As imagens desenhadas ficam num cache pequeno em memória
 * (as mesmas páginas são pedidas por vários alunos fazendo o mesmo simulado).
 */
@Component
public class ProvaPdfLeitor {

    /** 110 DPI: legível no celular e ~150–300 KB por página. */
    private static final float DPI = 110f;
    private static final int PAGINAS_EM_CACHE = 60;
    /**
     * Lado maior da imagem, em pixels, NUNCA passa disso: um PDF pode declarar páginas de até
     * 14400 pt (≈ 22000 px a 110 DPI ≈ 2 GB de memória), e qualquer aluno pode enviar PDF —
     * sem este teto, uma página "gigante" derrubaria o backend a cada visualização.
     */
    private static final float LADO_MAXIMO_PX = 2000f;
    /** Desenhar página é caro (CPU e memória): no máximo 2 ao mesmo tempo, o resto espera. */
    private final Semaphore desenhando = new Semaphore(2, true);

    /** Erro de leitura com mensagem já pronta para o aluno. */
    public static class PdfInvalidoException extends Exception {
        public PdfInvalidoException(String mensagem, Throwable causa) {
            super(mensagem, causa);
        }
    }

    private final Map<String, byte[]> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> maisAntiga) {
            return size() > PAGINAS_EM_CACHE;
        }
    };

    public int contarPaginas(byte[] pdf) throws PdfInvalidoException {
        try (PDDocument documento = abrir(pdf)) {
            return documento.getNumberOfPages();
        } catch (IOException e) {
            throw new PdfInvalidoException("Não consegui abrir esse arquivo como PDF.", e);
        }
    }

    /** Texto de cada página, na ordem (índice 0 = página 1). */
    public List<String> textoPorPagina(byte[] pdf) throws PdfInvalidoException {
        try (PDDocument documento = abrir(pdf)) {
            PDFTextStripper extrator = new PDFTextStripper();
            // Sem ordenar por posição: os cadernos do INEP são gravados coluna por coluna, e é
            // essa ordem que mantém a coluna da esquerda inteira antes da coluna da direita.
            extrator.setSortByPosition(false);
            List<String> paginas = new ArrayList<>();
            for (int i = 1; i <= documento.getNumberOfPages(); i++) {
                extrator.setStartPage(i);
                extrator.setEndPage(i);
                paginas.add(extrator.getText(documento));
            }
            return paginas;
        } catch (IOException e) {
            throw new PdfInvalidoException("Não consegui ler o texto desse PDF.", e);
        }
    }

    /** PNG de uma página (1 = primeira). `chaveCache` identifica o arquivo (ex.: id da prova). */
    public byte[] paginaComoPng(String chaveCache, byte[] pdf, int pagina) throws PdfInvalidoException {
        String chave = chaveCache + "#" + pagina;
        synchronized (cache) {
            byte[] pronta = cache.get(chave);
            if (pronta != null) return pronta;
        }
        byte[] png;
        desenhando.acquireUninterruptibly();
        try (PDDocument documento = abrir(pdf)) {
            if (pagina < 1 || pagina > documento.getNumberOfPages()) {
                throw new IllegalArgumentException("Página " + pagina + " não existe nessa prova.");
            }
            PDPage pag = documento.getPage(pagina - 1);
            PDRectangle caixa = pag.getCropBox();
            float ladoMaiorEmPontos = Math.max(caixa.getWidth(), caixa.getHeight()) * Math.max(pag.getUserUnit(), 1f);
            float escala = Math.min(DPI / 72f, LADO_MAXIMO_PX / Math.max(ladoMaiorEmPontos, 1f));
            BufferedImage imagem = new PDFRenderer(documento).renderImage(pagina - 1, escala, ImageType.RGB);
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            ImageIO.write(imagem, "png", saida);
            png = saida.toByteArray();
        } catch (IOException e) {
            throw new PdfInvalidoException("Não consegui desenhar essa página do PDF.", e);
        } finally {
            desenhando.release();
        }
        synchronized (cache) {
            cache.put(chave, png);
        }
        return png;
    }

    /** Esquece as imagens de uma prova (ex.: ela foi excluída). */
    public void esquecer(String chaveCache) {
        synchronized (cache) {
            cache.keySet().removeIf(k -> k.startsWith(chaveCache + "#"));
        }
    }

    private static PDDocument abrir(byte[] pdf) throws IOException {
        try {
            return Loader.loadPDF(pdf);
        } catch (InvalidPasswordException e) {
            throw new IOException("PDF protegido por senha.", e);
        }
    }
}
