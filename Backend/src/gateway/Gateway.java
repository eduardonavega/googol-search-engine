
package gateway;

import java.net.ConnectException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import common.IGateway;
import common.IBarrel;
import common.Config;
import common.RegistryAccess;
import common.RetryLogic;
import queue.IQueue;

/**
 * Gateway da aplicação de pesquisa distribuída.
 * - Mantém a API definida em IGateway.
 * - Encaminha pedidos para a fila de URLs (IQueue) e para os barrelLastUsed (IBarrel).
 * - Recolhe estatísticas de termos, URLs e tempos de resposta.
 *
 */
public class Gateway extends UnicastRemoteObject implements IGateway {

    // Dependência para a fila de URLs
    private final IQueue queue;

    // barrelLastUsed registados e instante da última utilização de cada um
    private final Map<IBarrel, Long> barrelLastUsed;

    // Tempos de resposta de cada barrel para cálculo de média
    private final Map<IBarrel, List<Long>> responseTimes;

    // Contagem de termos pesquisados
    private final Map<String, Integer> termFrequency;

    // Contagem de URLs consultadas
    private final Map<String, Integer> urlFrequency;

    private final Random random;

    public Gateway() throws RemoteException {
        super();
        this.barrelLastUsed = new HashMap<>();
        this.responseTimes = new HashMap<>();
        this.termFrequency = new HashMap<>();
        this.urlFrequency = new HashMap<>();
        this.random = new Random();

        String registryHost = Config.get("registry.host", "localhost");
        int registryPort = Config.getInt("registry.port", 1099);

        try {
            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);
            queue = (IQueue) registry.lookup("URLQueueInterface");
            System.out.println("[Gateway] URLQueue conectada com sucesso em " +
                            registryHost + ":" + registryPort + ".");
            for (String name : registry.list()) {
                if (name.startsWith("Barrel")) {
                    IBarrel barrel = (IBarrel) registry.lookup(name);
                    barrelLastUsed.put(barrel, 0L);
                    responseTimes.put(barrel, new ArrayList<>());
                    System.out.println("[Gateway] Barrel encontrado e registado: " + name);
                }
            }
        } catch (Exception e) {
            System.err.println("[Gateway] Erro ao conectar ao RMI Registry: " + e.getMessage());
            throw new RemoteException("Erro ao conectar ao RMI Registry", e);
        }
    }


    // -------------------- Escolha e gestão de barrelLastUsed --------------------

    /**
     * Escolhe um barrel para processar o pedido.
     * Prioridade:
     *  1) Barrel com melhor tempo médio de resposta (se todos tiverem estatísticas).
     *  2) Caso contrário, barrelLastUsed nunca usados (aleatório) ou o mais antigo (round-robin simples).
     *
     * Objetivo da refatoração: isolar lógica de escolha de barrel, tornar mais legível.
     */
    private IBarrel chooseBarrel() {
        synchronized (barrelLastUsed) {
            if (barrelLastUsed.isEmpty()) {
                return null;
            }

            boolean everyBarrelHasStats = responseTimes.values().stream()
                    .allMatch(list -> list != null && !list.isEmpty());

            if (everyBarrelHasStats) {
                IBarrel bestBarrel = null;
                double bestAverageTime = Double.MAX_VALUE;

                for (Map.Entry<IBarrel, List<Long>> entry : responseTimes.entrySet()) {
                    double average = entry.getValue().stream()
                            .mapToLong(Long::longValue)
                            .average()
                            .orElse(Double.MAX_VALUE);

                    if (average < bestAverageTime) {
                        bestAverageTime = average;
                        bestBarrel = entry.getKey();
                    }
                }

                if (bestBarrel != null) {
                    System.out.println("[Gateway] Barrel escolhido (menor tempo médio): "
                            + extractBarrelName(bestBarrel));
                    return bestBarrel;
                }
            }

            // Fallback: barrelLastUsed sem uso ainda ou o mais antigo
            List<IBarrel> neverUsed = new ArrayList<>();
            long oldestTimestamp = Long.MAX_VALUE;
            IBarrel oldestBarrel = null;

            for (Map.Entry<IBarrel, Long> entry : barrelLastUsed.entrySet()) {
                long lastUsed = entry.getValue();
                if (lastUsed == 0) {
                    neverUsed.add(entry.getKey());
                } else if (lastUsed < oldestTimestamp) {
                    oldestTimestamp = lastUsed;
                    oldestBarrel = entry.getKey();
                }
            }

            if (!neverUsed.isEmpty()) {
                return neverUsed.get(random.nextInt(neverUsed.size()));
            }

            return oldestBarrel;
        }
    }

    /**
     * Tenta reconectar a um barrel pelo nome no registry.
     *
     * Objetivo da refatoração: separar a lógica de reconexão, mantendo tolerância a falhas.
     */
    private boolean tryReconnect(String barrelName) {
        try {
            String registryHost = Config.get("registry.host", "localhost");
            int registryPort = Config.getInt("registry.port", 1099);
            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);

            IBarrel newBarrel = (IBarrel) registry.lookup(barrelName);
            synchronized (barrelLastUsed) {
                barrelLastUsed.put(newBarrel, 0L);
                responseTimes.put(newBarrel, new ArrayList<>());
            }
            System.out.println("[Gateway] Reconexão bem-sucedida ao " + barrelName);
            return true;
        } catch (Exception e) {
            System.err.println("[Gateway] Falha ao reconectar ao " + barrelName + ": " + e.getMessage());
            return false;
        }
    }


    // -------------------- Implementação de IGateway --------------------

    @Override
    public String indexURL(String url) throws RemoteException {
        if (queue != null) {
            queue.addURL(url);
            return "URL '" + url + "' indexado com sucesso!";
        }
        return "Erro: Queue não disponível.";
    }

    @Override
    public Map search(List searchTerms) throws RemoteException {
        List<String> terms = new ArrayList<>();
        for (Object t : searchTerms) {
            terms.add(String.valueOf(t));
        }

        synchronized (barrelLastUsed) {
            while (!barrelLastUsed.isEmpty()) {
                IBarrel selectedBarrel = chooseBarrel();
                if (selectedBarrel == null) {
                    return Map.of("Erro", "Ocorreu um erro na pesquisa");
                }

                try {
                    barrelLastUsed.put(selectedBarrel, System.currentTimeMillis());
                    long startTime = System.currentTimeMillis();
                    String barrelName = extractBarrelName(selectedBarrel);

                    Map rawResult = RetryLogic.executeWithRetry(
                        3,
                        2000,
                        () -> tryReconnect(barrelName),
                        () -> selectedBarrel.search(terms)
                    );

                    long elapsedTime = System.currentTimeMillis() - startTime;
                    updateInternalStats(selectedBarrel, terms, Collections.emptyList(), elapsedTime);

                    Map<String, String> sortedResult =
                        sortByIncomingLinks((Map<String, String>) rawResult, selectedBarrel);

                    return sortedResult;

                } catch (RemoteException e) {
                    if (isConnectionRefused(e)) {
                        System.out.println("[Gateway] Barrel inativo removido: "
                                + extractBarrelName(selectedBarrel));
                        barrelLastUsed.remove(selectedBarrel);
                        responseTimes.remove(selectedBarrel);
                        continue;
                    }
                    throw e;
                } 
            }
        }
        return Map.of("Erro", "Nenhum Barrel ativo disponível");
    }

    @Override
    public List<String> getIncomingLinks(String url) throws RemoteException {
        synchronized (barrelLastUsed) {
            while (!barrelLastUsed.isEmpty()) {
                IBarrel selectedBarrel = chooseBarrel();
                if (selectedBarrel == null) {
                    return List.of("Nenhum Barrel ativo disponível");
                }

                try {
                    barrelLastUsed.put(selectedBarrel, System.currentTimeMillis());
                    long startTime = System.currentTimeMillis();
                    String barrelName = extractBarrelName(selectedBarrel);

                    Collection<String> rawLinks = RetryLogic.executeWithRetry(
                            3,
                            2000,
                            () -> tryReconnect(barrelName),
                            () -> selectedBarrel.getIncomingLinks(url)
                    );

                    List<String> links = new ArrayList<>(rawLinks);
                    long elapsedTime = System.currentTimeMillis() - startTime;
                    updateInternalStats(selectedBarrel, Collections.emptyList(), List.of(url), elapsedTime);

                    // Ordena links por importância (número de incoming links, desc)
                    links.sort((a, b) -> {
                        try {
                            int countA = selectedBarrel.getIncomingLinks(a).size();
                            int countB = selectedBarrel.getIncomingLinks(b).size();
                            return Integer.compare(countB, countA);
                        } catch (RemoteException e) {
                            // Em caso de erro ao obter contagens, mantém ordem atual
                            return 0;
                        }
                    });

                    return links;
                } catch (RemoteException e) {
                    if (isConnectionRefused(e)) {
                        System.out.println("[Gateway] Barrel inativo removido: "
                                + extractBarrelName(selectedBarrel));
                        barrelLastUsed.remove(selectedBarrel);
                        responseTimes.remove(selectedBarrel);
                        continue;
                    }
                    throw e;
                }
            }
        }
        return List.of("Nenhum Barrel ativo disponível");
    }

    @Override
    public String getSystemStats() throws RemoteException {
        StringBuilder sb = new StringBuilder();
        sb.append("===== Estatísticas do Sistema =====\n\n");
        sb.append("=== Top 10 Termos Mais Pesquisados ===\n");
        printTop10(termFrequency, sb);

        sb.append("\n=== Top 10 URLs Mais Consultadas ===\n");
        printTop10(urlFrequency, sb);

        sb.append("\n=== Estatísticas de Cada Barrel (Ativos) ===\n\n");
        boolean anyBarrelWithStats = false;

        synchronized (barrelLastUsed) {
            List<IBarrel> toRemove = new ArrayList<>();

            for (IBarrel barrel : barrelLastUsed.keySet()) {
                try {
                    String stats = barrel.getSystemStats();
                    if (stats == null || stats.isEmpty()) {
                        continue;
                    }

                    double averageResponseTime = getAverageResponseTime(barrel);
                    int count = responseTimes.getOrDefault(barrel, List.of()).size();

                    sb.append(stats.trim()).append("\n")
                      .append("Tempo médio de resposta: ")
                      .append(String.format("%.2f ms (baseado em %d consultas)", averageResponseTime, count))
                      .append("\n\n");

                    anyBarrelWithStats = true;
                } catch (RemoteException e) {
                    if (isConnectionRefused(e)) {
                        toRemove.add(barrel);
                    }
                }
            }

            for (IBarrel barrelToRemove : toRemove) {
                System.out.println("[Gateway] Barrel inativo removido (estatísticas): "
                        + extractBarrelName(barrelToRemove));
                barrelLastUsed.remove(barrelToRemove);
                responseTimes.remove(barrelToRemove);
            }
        }

        if (!anyBarrelWithStats) {
            sb.append("(Nenhum barrel ativo disponível)\n");
        }

        return sb.toString();
    }

    @Override
    public synchronized void registerBarrel(IBarrel barrel) throws RemoteException {
        if (!barrelLastUsed.containsKey(barrel)) {
            barrelLastUsed.put(barrel, 0L);
            responseTimes.put(barrel, new ArrayList<>());
            System.out.println("[Gateway] Novo Barrel registado dinamicamente: " + extractBarrelName(barrel));
        } else {
            System.out.println("[Gateway] Barrel já estava registado: " + extractBarrelName(barrel));
        }
    }

    // -------------------- Métodos auxiliares de estatísticas --------------------

    /**
     * Atualiza contagem de termos/URLs e tempo de resposta para o barrel.
     *
     * Objetivo da refatoração: centralizar atualização de estatísticas para evitar duplicação.
     */
    private void updateInternalStats(IBarrel barrel,
                                     List<String> terms,
                                     List<String> urls,
                                     long elapsedMillis) {

        for (String term : terms) {
            termFrequency.put(term, termFrequency.getOrDefault(term, 0) + 1);
        }

        for (String url : urls) {
            urlFrequency.put(url, urlFrequency.getOrDefault(url, 0) + 1);
        }

        responseTimes
                .computeIfAbsent(barrel, k -> new ArrayList<>())
                .add(elapsedMillis);
    }

    private void printTop10(Map<String, Integer> frequencyMap, StringBuilder sb) {
        if (frequencyMap.isEmpty()) {
            sb.append("Sem dados disponíveis.\n");
            return;
        }

        frequencyMap.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(10)
                .forEach(e -> sb.append(e.getKey())
                        .append(" -> ")
                        .append(e.getValue())
                        .append(" vezes\n"));
    }

    private double getAverageResponseTime(IBarrel barrel) {
        List<Long> times = responseTimes.get(barrel);
        if (times == null || times.isEmpty()) {
            return 0.0;
        }
        return times.stream().mapToLong(Long::longValue).average().orElse(0.0);
    }

    /**
     * Ordena URLs por número de incoming links (importância) desc, usando um barrel.
     *
     * Objetivo da refatoração: isolar regra de ordenação e manter search() mais limpo.
     */
    private Map<String, String> sortByIncomingLinks(Map<String, String> rawResult,
                                                IBarrel barrel) {
    // URLs vindas do barrel
    List<String> sortedUrls = new ArrayList<>(rawResult.keySet());

    // ordenar por número de incoming links
    sortedUrls.sort((urlA, urlB) -> {
        try {
            int countA = barrel.getIncomingLinks(urlA).size();
            int countB = barrel.getIncomingLinks(urlB).size();
            return Integer.compare(countB, countA);
        } catch (RemoteException e) {
            return 0;
        }
    });

    Map<String, String> sortedResult = new LinkedHashMap<>();
        for (String url : sortedUrls) {
            try {
                int count = barrel.getIncomingLinks(url).size();
                String snippet = rawResult.getOrDefault(url, "");
                // junta snippet + número de incoming links
                String description;
                if (!snippet.isEmpty()) {
                    description = snippet + " [" + count + " incoming links]";
                } else {
                    description = count + " incoming links";
                }
                sortedResult.put(url, description);
            } catch (RemoteException e) {
                sortedResult.put(url, "Erro ao obter ligações");
            }
        }
        return sortedResult;
    }

    // -------------------- Helpers de erros e nomes --------------------

    /**
     * Verifica se uma RemoteException foi causada por ConnectException (barrel em baixo).
     *
     * Objetivo da refatoração: reutilizar esta verificação em vários pontos.
     */
    private boolean isConnectionRefused(RemoteException e) {
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause instanceof ConnectException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * Tenta obter o nome de um barrel a partir do RMI Registry.
     * Se falhar, devolve um identificador genérico.
     *
     * Objetivo da refatoração: logs mais informativos em todos os pontos que referem barrelLastUsed.
     */
    private String extractBarrelName(IBarrel barrel) {
        try {
            Registry registry = LocateRegistry.getRegistry(
                    Config.get("registry.host", "localhost"), Config.getInt("registry.port", 1099));
            for (String name : registry.list()) {
                try {
                    if (registry.lookup(name).equals(barrel)) {
                        return name;
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return "BarrelDesconhecido";
    }

    // -------------------- Arranque da Gateway --------------------

    public static void main(String[] args) {
        try {
            String registryHost = Config.get("registry.host", "localhost");
            int registryPort = Config.getInt("registry.port", 1099);
            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);
            Gateway gateway = new Gateway();
            RegistryAccess.rebind(registry, "Gateway", gateway);
            System.out.println("[Gateway] Gateway registrada no RMI Registry (" +
                            registryHost + ":" + registryPort + ").");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

}
