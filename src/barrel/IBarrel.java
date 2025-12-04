package barrel;

import common.PageData;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Interface remota de um Barrel.
 *
 * Um Barrel é um nó de armazenamento/indexação que:
 *  - recebe páginas processadas pelos downloaders,
 *  - mantém um índice invertido (palavra -> URLs),
 *  - armazena links de entrada entre páginas,
 *  - responde a pesquisas e pedidos de estatísticas locais.
 */
public interface IBarrel extends Remote {

    /**
     * Armazena informação de uma página no barrel.
     * Inclui URL, título, palavras extraídas e links de saída.
     *
     * @param page objeto PageData com os dados completos da página.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void storePage(PageData page) throws RemoteException;

    /**
     * Executa uma pesquisa local neste barrel usando os termos fornecidos.
     *
     * @param terms lista de termos (palavras) a procurar no índice invertido.
     * @return mapa URL -> descrição ou resumo para cada página correspondente.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    Map search(List terms) throws RemoteException;

    /**
     * Devolve o conjunto de URLs que possuem links para a URL dada (incoming links).
     *
     * @param url URL alvo para a qual se pretendem os links de entrada.
     * @return conjunto de URLs que apontam para a página indicada.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    Set getIncomingLinks(String url) throws RemoteException;

    /**
     * Indica se o barrel se considera ativo e pronto a servir pedidos.
     *
     * @return true se o barrel estiver operacional, false caso contrário.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    boolean isActive() throws RemoteException;

    /**
     * Devolve o número de entradas de índice que este barrel mantém.
     * Pode ser usado para estatísticas ou balanceamento.
     *
     * @return tamanho do índice (por exemplo, número de termos indexados).
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    int getIndexSize() throws RemoteException;

    /**
     * Devolve o índice invertido mantido neste barrel.
     *
     * @return mapa termo -> conjunto de URLs onde o termo ocorre.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    Map getInvertedIndex() throws RemoteException;

    /**
     * Devolve a estrutura completa de links de entrada armazenada neste barrel.
     *
     * @return mapa URL -> conjunto de URLs que apontam para ela.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    Map getIncomingLinksMap() throws RemoteException;

    /**
     * Verifica se uma determinada URL já está indexada neste barrel.
     *
     * @param url URL a verificar.
     * @return true se a URL já existir no índice local, false caso contrário.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    boolean isUrlInBarrel(String url) throws RemoteException;

    /**
     * Devolve o nome lógico do barrel (por exemplo, "Barrel357094").
     * Útil para logs, identificação e reconexão via RMI Registry.
     *
     * @return nome lógico/identificador do barrel.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    String getName() throws RemoteException;

    /**
     * Devolve estatísticas locais deste barrel.
     * Pode incluir número de páginas indexadas, termos, etc.
     *
     * @return string formatada com estatísticas do barrel.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    String getSystemStats() throws RemoteException;
}