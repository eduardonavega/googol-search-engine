
package gateway;

import barrel.IBarrel;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;
import java.util.Map;

/**
 * Interface remota da Gateway.
 *
 * A Gateway é o ponto de entrada para os clientes:
 *  - recebe pedidos de indexação de URLs,
 *  - encaminha pesquisas para os barrels disponíveis,
 *  - obtém links de entrada para páginas,
 *  - agrega estatísticas globais do sistema,
 *  - permite o registo dinâmico de novos barrels.
 */
public interface IGateway extends Remote {

    /**
     * Pede à Gateway que coloque uma nova URL na fila para ser indexada.
     * A Gateway delega esta operação na IQueue remota.
     *
     * @param url URL da página que o cliente pretende que seja indexada.
     * @return mensagem de confirmação ou erro, dependente do estado da queue.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    String indexURL(String url) throws RemoteException;

    /**
     * Executa uma pesquisa distribuída pelos barrels.
     * A Gateway escolhe um barrel adequado, encaminha os termos e devolve os resultados ao cliente.
     *
     * @param terms lista de termos de pesquisa (palavras ou tokens) fornecidos pelo cliente.
     * @return mapa URL -> descrição/resumo associado, já ordenado por relevância.
     * @throws RemoteException se não for possível contactar um barrel ativo.
     */
    Map search(List terms) throws RemoteException;

    /**
     * Obtém os links de entrada (incoming links) para uma determinada página.
     * A Gateway delega a consulta num barrel e devolve os URLs que apontam para a página.
     *
     * @param url URL da página alvo para a qual se pretendem os links de entrada.
     * @return lista de URLs que apontam para a página dada, ou mensagens de erro.
     * @throws RemoteException se não for possível contactar um barrel ativo.
     */
    List getIncomingLinks(String url) throws RemoteException;

    /**
     * Devolve uma string com estatísticas globais do sistema.
     * Inclui informação agregada a partir dos vários barrels (por exemplo, termos mais pesquisados).
     *
     * @return texto formatado com estatísticas de utilização e desempenho.
     * @throws RemoteException se ocorrer um problema de comunicação com a Gateway ou barrels.
     */
    String getSystemStats() throws RemoteException;

    /**
     * Regista dinamicamente um novo barrel na Gateway.
     * Usado quando um barrel arranca ou recupera de falha e se anuncia à Gateway.
     *
     * @param barrel referência remota para o barrel a registar.
     * @throws RemoteException se ocorrer um problema de comunicação RMI.
     */
    void registerBarrel(IBarrel barrel) throws RemoteException;
}
