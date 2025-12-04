package multicast;

import barrel.IBarrel;
import common.PageData;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/**
 * Implementa um multicast fiável de PageData para múltiplos barrels.
 *
 * Protocolo:
 *  - Em cada tentativa, envia storePage(data) para todos os barrels ainda pendentes, em paralelo.
 *  - Espera até ackTimeoutMs por cada resposta (Future).
 *  - Barrels que lançam RemoteException, timeouts ou retornam false
 *    permanecem na lista pendente para nova tentativa.
 *  - Entre tentativas, aplica backoff exponencial no tempo de espera.
 *  - No final, devolve a lista dos barrels que nunca confirmaram (falha definitiva).
 */
public class ReliableMulticast {

    private final int maxRetries;
    private final int ackTimeoutMs;
    private final ExecutorService executor;
    private final int backoffFactor; 

    public ReliableMulticast(int maxRetries, int ackTimeoutMs, int maxThreads, int backoffFactor) {
        this.maxRetries = maxRetries;
        this.ackTimeoutMs = ackTimeoutMs;
        this.executor = Executors.newFixedThreadPool(maxThreads); 
        this.backoffFactor = backoffFactor;
    }

    @SuppressWarnings("unchecked")
    public List<IBarrel> multicastToBarrels(List<IBarrel> barrels, PageData data) {
        if (barrels == null || barrels.isEmpty()) {
            System.err.println("[Multicast] Nenhum barrel disponível!");
            return new ArrayList<>();
        }

        // pendingBarrels: barrels que ainda não confirmaram com sucesso
        List<IBarrel> pendingBarrels = new ArrayList<>(barrels);
        int attempt = 0;

        while (!pendingBarrels.isEmpty() && attempt < maxRetries) {
            attempt++;
            System.out.println("[Multicast] Tentativa " + attempt
                    + " de envio para " + pendingBarrels.size() + " barrels...");

            List<Future<Boolean>> futures = submitStoreTasks(pendingBarrels, data);
            List<IBarrel> failedThisRound = collectFailedBarrels(pendingBarrels, futures);

            if (!failedThisRound.isEmpty()) {
                applyBackoffDelay(attempt);
            }

            // Apenas os que falharam permanecem pendentes para nova tentativa
            pendingBarrels = failedThisRound;
        }

        if (!pendingBarrels.isEmpty()) {
            System.err.println("[Multicast] Nem todos os barrels confirmaram após "
                    + maxRetries + " tentativas: " + pendingBarrels.size() + " falharam.");
        } else {
            System.out.println("[Multicast] Todos os barrels confirmaram com sucesso.");
        }

        // Devolve a lista dos barrels que falharam definitivamente
        return pendingBarrels;
    }

    //métodos auxiliares (mesmo comportamento, mais claros)

    /** Submete tarefas de storePage em paralelo para todos os barrels pendentes. */
    private List<Future<Boolean>> submitStoreTasks(List<IBarrel> pendingBarrels, PageData data) {
        List<Future<Boolean>> futures = new ArrayList<>();
        for (IBarrel barrel : pendingBarrels) {
            futures.add(executor.submit(() -> callStorePage(barrel, data)));
        }
        return futures;
    }

    /**
     * Executa storePage(data) para um barrel.
     * Retorna true em sucesso, false em RemoteException (mantém semântica original).
     */
    private boolean callStorePage(IBarrel barrel, PageData data) {
        try {
            barrel.storePage(data);
            return true;
        } catch (RemoteException e) {
            System.err.println("[Multicast] Falha no barrel: " + e.getMessage());
            return false;
        }
    }

    /**
     * Percorre os futures, respeitando o timeout por barrel, e
     * constrói a lista de barrels que falharam nesta tentativa.
     */
    private List<IBarrel> collectFailedBarrels(List<IBarrel> pendingBarrels,
                                               List<Future<Boolean>> futures) {
        List<IBarrel> failedBarrels = new ArrayList<>();

        for (int i = 0; i < futures.size(); i++) {
            Future<Boolean> future = futures.get(i);
            IBarrel barrel = pendingBarrels.get(i);

            try {
                Boolean success = future.get(ackTimeoutMs, TimeUnit.MILLISECONDS);
                if (Boolean.FALSE.equals(success)) {
                    failedBarrels.add(barrel);
                }
            } catch (InterruptedException | TimeoutException e) {
                System.err.println("[Multicast] Timeout ou interrupção para o barrel: " + barrel);
                failedBarrels.add(barrel);
            } catch (Exception e) {
                System.err.println("[Multicast] Erro desconhecido no barrel: " + e.getMessage());
                failedBarrels.add(barrel);
            }
        }

        return failedBarrels;
    }

    /** Aplica o backoff exponencial entre tentativas, mantendo o mesmo cálculo de tempo. */
    private void applyBackoffDelay(int attempt) {
        try {
            long backoffTime = (long) Math.pow(backoffFactor, attempt) * ackTimeoutMs;
            System.out.println("[Multicast] Aguardando " + backoffTime + "ms antes de nova tentativa.");
            Thread.sleep(backoffTime);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // Restaura a interrupção
            System.err.println("[Multicast] A thread foi interrompida durante o backoff.");
        }
    }
}
