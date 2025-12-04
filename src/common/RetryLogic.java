package common;

import java.rmi.RemoteException;

/**
 * Mecanismo genérico de retry para operações remotas.
 *
 * Esta classe é usada em vários módulos (Client, Gateway, Downloader, etc.)
 * para evitar duplicação de código de tentativas sucessivas, delays e lógica
 * opcional de reconexão.
 *
 * Client:
 * <pre>
 * String resposta = RetryLogic.executeWithRetry(
 *     3,
 *     1000,
 *     Client::attemptReconnection,
 *     () -> gateway.indexURL(url)
 * );
 * </pre>
 *
 * Downloader:
 * <pre>
 * RetryLogic.executeWithRetry(
 *     3,
 *     2000,
 *     this::reconnectQueue,
 *     () -> { queue.addURL(url); return null; }
 * );
 * </pre>
 */
public class RetryLogic {

    /**
     * Representa uma operação remota que pode falhar com RemoteException.
     * O tipo genérico R corresponde ao valor de retorno da operação.
     */
    @FunctionalInterface
    public interface Operation<R> {
        R execute() throws RemoteException;
    }

    /**
     * Ação de reconexão opcional, chamada quando todas as tentativas falham.
     * Deve devolver true se a reconexão tiver sucesso (pode fazer novo retry),
     * ou false caso contrário.
     */
    @FunctionalInterface
    public interface ReconnectAction {
        boolean reconnect();
    }

    /**
     * Executa a operação remota com lógica de retry e reconexão opcional.
     *
     * Fluxo:
     *  - Tenta executar a operação até {@code retries} vezes.
     *  - Entre tentativas, aguarda {@code delay} milissegundos.
     *  - Se todas falharem, e {@code reconnect} não for null, invoca
     *    {@code reconnect.reconnect()}:
     *      - Se true: escreve log e executa a operação mais uma vez.
     *      - Se false: lança RemoteException final.
     *
     * @param retries   número máximo de tentativas antes de considerar falha.
     * @param delay     atraso em milissegundos entre cada tentativa.
     * @param reconnect ação opcional de reconexão a executar após esgotar as tentativas.
     * @param operation operação remota a executar com retry.
     * @param <R>       tipo de retorno da operação remota.
     * @return resultado da operação caso tenha sucesso em alguma tentativa.
     * @throws RemoteException se todas as tentativas (e eventual reconexão) falharem.
     */
    public static <R> R executeWithRetry(int retries,
                                         long delay,
                                         ReconnectAction reconnect,
                                         Operation<R> operation) throws RemoteException {
        int attempt = 0;

        while (attempt < retries) {
            try {
                return operation.execute();
            } catch (RemoteException e) {
                attempt++;
                System.err.println("[RetryLogic] Falha ao executar operação (tentativa "
                        + attempt + "/" + retries + "): " + e.getMessage());

                if (attempt >= retries) {
                    // Todas as tentativas falharam: tentar reconexão, se existir ação
                    if (reconnect != null && reconnect.reconnect()) {
                        System.out.println("[RetryLogic] Reconexão bem-sucedida. Tentando novamente a operação...");
                        return operation.execute();
                    } else {
                        throw new RemoteException(
                                "Falha após múltiplas tentativas e reconexão não sucedida.", e);
                    }
                }

                // Aguarda antes da próxima tentativa
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt(); // preserva estado da thread
                    throw new RemoteException("Thread interrompida durante retries", ie);
                }
            }
        }

        // Fluxo teórico inalcançável (tudo retorna ou lança antes)
        return null;
    }
}
