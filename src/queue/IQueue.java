package queue;

import downloader.IDownloader;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Interface remota para a fila de URLs (URLQueue).
 *
 * A Queue é responsável por:
 *  - receber URLs para indexação,
 *  - armazenar URLs pendentes,
 *  - distribuir trabalho para os downloaders disponíveis
 *    de forma coordenada.
 */
public interface IQueue extends Remote {

    /**
     * Adiciona uma única URL à fila de trabalho.
     *
     * @param url URL a adicionar à fila para ser posteriormente entregue a um downloader.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void addURL(String url) throws RemoteException;

    /**
     * Adiciona uma lista de URLs à fila de trabalho.
     *
     * @param urls lista de URLs a colocar na fila para indexação.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void addURLs(List urls) throws RemoteException;

    /**
     * Retira e devolve a próxima URL disponível na fila.
     * Tipicamente chamada por um downloader quando precisa de novo trabalho.
     *
     * @return próxima URL pendente, ou null se a fila estiver vazia.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    String getNextURL() throws RemoteException;

    /**
     * Devolve o tamanho atual da fila de URLs.
     *
     * @return número de URLs atualmente pendentes na fila.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    int getQueueSize() throws RemoteException;

    /**
     * Regista um novo downloader na queue.
     * Permite que a queue saiba que este downloader está disponível
     * para receber trabalho.
     *
     * @param downloader referência remota para o downloader que se está a registar.
     * @param id identificador lógico/numérico do downloader.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void registerDownloader(IDownloader downloader, int id) throws RemoteException;

    /**
     * Notifica a queue de que um downloader terminou a tarefa atual
     * e está novamente disponível para receber URLs.
     *
     * @param downloader referência remota para o downloader que ficou livre.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void notifyDownloaderAvailable(IDownloader downloader) throws RemoteException;
}
