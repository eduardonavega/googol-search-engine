package downloader;

import common.IBarrel;
import java.rmi.Remote;
import java.rmi.RemoteException;

/**
 * Interface remota de um Downloader (crawler).
 *
 * Um Downloader:
 *  - recebe URLs da queue para processar,
 *  - faz o download e parsing da página,
 *  - envia os dados extraídos para os barrels registados.
 */
public interface IDownloader extends Remote {

    /**
     * Atribui uma nova URL ao downloader para processamento.
     * Tipicamente chamada pela IQueue quando há trabalho disponível.
     *
     * @param url URL da página que o downloader deve descarregar e processar.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void takeURL(String url) throws RemoteException;

    /**
     * Notifica o sistema de que o downloader terminou a tarefa atual.
     * A queue pode usar esta informação para voltar a marcar o downloader como disponível.
     *
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void notifyFinished() throws RemoteException;

    /**
     * Informa o downloader da existência de um novo barrel.
     * Permite ao downloader enviar páginas também para esse barrel,
     * suportando escalabilidade dinâmica do sistema.
     *
     * @param newBarrel referência remota para o barrel recentemente registado.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void addBarrel(IBarrel newBarrel) throws RemoteException;
}
