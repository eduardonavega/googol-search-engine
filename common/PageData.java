package common;

import java.io.Serializable;
import java.util.List;

/**
 * Estrutura de dados serializável que representa o resultado do processamento
 * de uma página Web pelo Downloader.
 *
 * É enviada via RMI dos Downloaders para os Barrels, que usam estes campos
 * para construir o índice invertido e o grafo de ligações (incoming links)
 * no sistema de pesquisa distribuído.
 */
public class PageData implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * URL canónica da página descarregada.
     * Usada pelos Barrels como identificador principal da página nos índices.
     */
    private String url;

    /**
     * Título HTML da página (conteúdo de &lt;title&gt;).
     * Pode ser exibido ao utilizador nos resultados de pesquisa.
     */
    private String title;

    /**
     * Lista de palavras extraídas do corpo de texto da página.
     * Usada para construir o índice invertido (termo -> conjunto de URLs).
     */
    private List words;

    /**
     * Lista de URLs apontadas por esta página (links de saída).
     * Usada pelos Barrels para construir o grafo de incoming links,
     * isto é, para cada URL de destino, saber que esta página aponta para ela.
     */
    private List outgoingLinks;

    /** Citação curta / snippet de texto para mostrar nos resultados. */
    private String snippet;

    /**
     * Cria um novo objeto PageData com todos os campos necessários
     * para a indexação distribuída.
     *
     * @param url           URL da página processada.
     * @param title         título HTML da página.
     * @param words         palavras extraídas do texto da página.
     * @param outgoingLinks links externos encontrados na página.
     * @param snippet       citação curta de texto para mostrar nos resultados.
     */
    public PageData(String url, String title, List words, List outgoingLinks, String snippet) {
    this.url = url;
    this.title = title;
    this.words = words;
    this.outgoingLinks = outgoingLinks;
    this.snippet = snippet;
    }

    public PageData(String url, String title, List words, List outgoingLinks) {
        this(url, title, words, outgoingLinks, null);
    }

    /** @return URL da página processada. */
    public String getUrl() {
        return url;
    }

    /** @return título HTML da página. */
    public String getTitle() {
        return title;
    }

    /** @return lista de palavras usadas para indexação de conteúdo. */
    public List getWords() {
        return words;
    }

    /** @return lista de URLs apontadas por esta página (links de saída). */
    public List getOutgoingLinks() {
        return outgoingLinks;
    }

    /** @return citação curta / snippet associado à página. */
    public String getSnippet() {
        return snippet;
    }
}
