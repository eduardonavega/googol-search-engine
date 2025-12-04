package barrel;

import common.PageData;
import downloader.IDownloader;
import gateway.IGateway;
import java.net.InetAddress;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;


// Implementação de um Barrel (nó de armazenamento).
// Cada barrel mantém um índice invertido local e o grafo de incoming links,
// podendo sincronizar o seu estado com outros barrels no arranque.


public class Barrel extends UnicastRemoteObject implements IBarrel {

    /** Índice invertido: termo -> conjunto de URLs onde o termo ocorre. */
    private final Map<String, Set<String>> invertedIndex = new HashMap<>();

    /** Incoming links: URL -> conjunto de URLs que apontam para ela. */
    private final Map<String, Set<String>> incomingLinksIndex = new HashMap<>();

    /** Nome lógico deste barrel (ex.: "Barrel357094"). */
    private final String barrelName;

    /** Indica se este barrel já está operacional (aceita storePage). */
    private boolean active = false;

    public Barrel(String name) throws RemoteException {
        super();
        this.barrelName = name;
    }

    // Acesso aos índices (cópia profunda)


    @Override
    public synchronized Map<String, Set<String>> getInvertedIndex() throws RemoteException {
        Map<String, Set<String>> copy = new HashMap<>();
        for (var entry : invertedIndex.entrySet()) {
            copy.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
        return copy;
    }

    @Override
    public synchronized Map<String, Set<String>> getIncomingLinksMap() throws RemoteException {
        Map<String, Set<String>> copy = new HashMap<>();
        for (var entry : incomingLinksIndex.entrySet()) {
            copy.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
        return copy;
    }

    @Override
    public synchronized Set<String> getIncomingLinks(String url) throws RemoteException {
        return incomingLinksIndex.getOrDefault(url, Collections.emptySet());
    }

    @Override
    public int getIndexSize() throws RemoteException {
        return invertedIndex.size();
    }

    @Override
    public boolean isActive() throws RemoteException {
        return active;
    }

    // Armazenamento de páginas (semântica do índice e dos incoming links)

    
    @Override
    public synchronized void storePage(PageData page) throws RemoteException {
        if (!active) {
            System.out.println("[" + barrelName + "] Em modo read-only. Ignorando storePage().");
            return;
        }

        String url = page.getUrl();

        // palavras
        for (Object wordObj : page.getWords()) {
            String word = String.valueOf(wordObj);
            invertedIndex
                    .computeIfAbsent(word.toLowerCase(), _ -> new HashSet<>())
                    .add(url);
        }

        // outgoing links
        for (Object linkObj : page.getOutgoingLinks()) {
            String outgoingLink = String.valueOf(linkObj);
            incomingLinksIndex
                    .computeIfAbsent(outgoingLink, _ -> new HashSet<>())
                    .add(url);
        }

        System.out.println("[" + barrelName + "] Página armazenada: " + url);
    }


    // Descoberta e sincronização inicial de índices


    /**
     * Descobre outros barrels no registry e, se possível, copia o índice de um barrel ativo.
     * Se nenhum barrel ativo for encontrado, este torna-se o primeiro barrel da rede.
     *
     * Região crítica: após sincronização bem-sucedida ou assunção de primeiro barrel,
     * o estado active é colocado a true.
     */
    private void discoverAndSyncWithCluster(Registry registry) {
        try {
            String[] boundNames = registry.list();

            for (String boundName : boundNames) {
                if (boundName.startsWith("Barrel") && !boundName.equals(barrelName)) {
                    try {
                        IBarrel otherBarrel = (IBarrel) registry.lookup(boundName);

                        // Só copia de barrels que se apresentam como ativos
                        if (!otherBarrel.isActive()) {
                            continue;
                        }

                        System.out.println("[" + barrelName + "] Encontrado barrel ativo: " + boundName);
                        System.out.println("[" + barrelName + "] Copiando índice de " + boundName + "...");

                        copyIndexFrom(otherBarrel);

                        synchronized (this) {
                            active = true;
                        }

                        System.out.println("[" + barrelName + "] Sincronização concluída. Agora ativo!");
                        notifyDownloadersActive(registry);
                        System.out.println("[" + barrelName + "] Barrel totalmente operacional e pronto para receber páginas!");
                        return; // já sincronizou com um barrel ativo
                    } catch (RemoteException e) {
                        System.err.println("[" + barrelName + "] Barrel " + boundName + " inativo/indisponível, ignorado.");
                    }
                }
            }

            // Se não encontrou nenhum barrel ativo → é o primeiro da rede
            System.out.println("[" + barrelName + "] Primeiro barrel da rede. Marcado como ativo.");
            synchronized (this) {
                active = true;
            }
            notifyDownloadersActive(registry);
            System.out.println("[" + barrelName + "] Barrel totalmente operacional e pronto para receber páginas!");

        } catch (Exception e) {
            System.err.println("[" + barrelName + "] Erro na autodescoberta: " + e.getMessage());
        }
    }

    /**
     * Copia o índice invertido e o mapa de incoming links de outro barrel.
     * Mantém a semântica de união: os dados locais são fundidos com os remotos.
     *
     * synchronized: protege as estruturas invertedIndex e incomingLinksIndex
     * durante a fusão, garantindo consistência caso haja chamadores concorrentes.
     */
    private synchronized void copyIndexFrom(IBarrel sourceBarrel) throws RemoteException {
        try {
            Map<String, Set<String>> sourceInvertedIndex = sourceBarrel.getInvertedIndex();
            Map<String, Set<String>> sourceIncomingLinks = sourceBarrel.getIncomingLinksMap();

            for (Map.Entry<String, Set<String>> entry : sourceInvertedIndex.entrySet()) {
                invertedIndex.merge(entry.getKey(), entry.getValue(), (localSet, remoteSet) -> {
                    localSet.addAll(remoteSet);
                    return localSet;
                });
            }

            for (Map.Entry<String, Set<String>> entry : sourceIncomingLinks.entrySet()) {
                incomingLinksIndex.merge(entry.getKey(), entry.getValue(), (localSet, remoteSet) -> {
                    localSet.addAll(remoteSet);
                    return localSet;
                });
            }

        } catch (RemoteException e) {
            System.err.println("[" + barrelName + "] Falha durante cópia de índice: " + e.getMessage());
            throw e;
        }
    }

    // Notificação de downloaders sobre barrel ativo

    /**
     * Percorre o registry à procura de downloaders e invoca addBarrel(this) em cada um.
     * Assim, downloaders passam a enviar páginas também para este novo barrel.
     */

    private void notifyDownloadersActive(Registry registry) {
        try {
            String[] boundNames = registry.list();
            for (String boundName : boundNames) {
                if (boundName.startsWith("Downloader")) {
                    try {
                        IDownloader downloader = (IDownloader) registry.lookup(boundName);
                        downloader.addBarrel(this); // callback remoto
                        System.out.println("[" + barrelName + "] Notificado " + boundName + " sobre novo barrel ativo.");
                    } catch (Exception e) {
                        System.err.println("[" + barrelName + "] Falha ao notificar " + boundName + ": " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[" + barrelName + "] Erro ao notificar downloaders: " + e.getMessage());
        }
    }

    // Pesquisa e utilitários

    @Override
    public synchronized Map<String, String> search(List terms) throws RemoteException {
        Map<String, String> results = new LinkedHashMap<>();

        for (Object termObj : terms) {
            String term = String.valueOf(termObj);
            Set<String> urlsForTerm = invertedIndex.get(term.toLowerCase());
            if (urlsForTerm != null) {
                for (String url : urlsForTerm) {
                    // Mantém a lógica original de descrição simples "Contém: termo"
                    results.put(url, "Contém: " + term);
                }
            }
        }

        return results;
    }

    @Override
    public synchronized boolean isUrlInBarrel(String url) throws RemoteException {
        // Mantém a semântica original: verifica se a URL aparece em algum conjunto de incomingLinks.
        for (Set<String> origins : incomingLinksIndex.values()) {
            if (origins.contains(url)) {
                return true;
            }
        }
        return false;
    }

    // Impressão detalhada dos índices, para debug via consola. //
    public synchronized void printStoredLinks() {
        System.out.println("\n===== [" + barrelName + "] LINKS NO ÍNDICE INVERTIDO =====");
        for (Map.Entry<String, Set<String>> entry : invertedIndex.entrySet()) {
            System.out.println("Palavra: " + entry.getKey());
            for (String url : entry.getValue()) {
                System.out.println(" - " + url);
            }
        }

        System.out.println("\n===== [" + barrelName + "] LINKS RECEBIDOS (incomingLinks) =====");
        for (Map.Entry<String, Set<String>> entry : incomingLinksIndex.entrySet()) {
            System.out.println("URL: " + entry.getKey() + " <- apontado por:");
            for (String origin : entry.getValue()) {
                System.out.println(" - " + origin);
            }
        }
        System.out.println("=============================================\n");
    }

    @Override
    public synchronized String getSystemStats() throws RemoteException {
        int invertedSize = invertedIndex.size();
        int incomingSize = incomingLinksIndex.size();
        int total = invertedSize + incomingSize;

        String status = active ? "Ativo" : "Inativo";

        return "=== Estatísticas de " + barrelName + " ===\n"
                + "Tamanho do índice invertido: " + invertedSize + "\n"
                + "Número de entradas em incomingLinks: " + incomingSize + "\n"
                + "Total combinado: " + total + "\n"
                + "Estado: " + status + "\n";
    }

    @Override
    public String toString() {
        return "[" + barrelName + "]";
    }

    @Override
    public String getName() throws RemoteException {
        return barrelName;
    }

    // Main: arranque e registo no registry + Gateway

    public static void main(String[] args) {
        try {
            // Gera automaticamente o nome do barrel
            String name = "Barrel" + (ProcessHandle.current().pid() * 10 + new Random().nextInt(1000));

            // Lê IP e porto do Registry com padrão automático
            String registryHost = args.length > 0 ? args[0] : "localhost";
            int registryPort = args.length > 1 ? Integer.parseInt(args[1]) : 1099;

            String localIP = InetAddress.getLocalHost().getHostAddress();
            System.setProperty("java.rmi.server.hostname", localIP);
            System.out.println("[INFO] RMI hostname definido como: " + localIP);

            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);

            Barrel barrel = new Barrel(name);
            registry.rebind(name, barrel);
            System.out.println("[" + name + "] Registado no RMI Registry.");

            // Descobrir automaticamente outros barrels e sincronizar índice
            barrel.discoverAndSyncWithCluster(registry);

            // Thread para registo na Gateway com retry simples
            startGatewayRegistrationThread(registry, barrel, name);

            // Thread para comandos administrativos no terminal
            startConsoleCommandThread(registry, barrel, name);

            // Mantém o processo vivo
            synchronized (barrel) {
                barrel.wait();
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void startGatewayRegistrationThread(Registry registry, Barrel barrel, String barrelName) {
        new Thread(() -> {
            boolean registered = false;
            while (!registered) {
                try {
                    IGateway gateway = (IGateway) registry.lookup("Gateway");
                    gateway.registerBarrel(barrel);
                    System.out.println("[" + barrelName + "] Barrel registado com sucesso na Gateway!");
                    registered = true;
                } catch (Exception e) {
                    System.out.println("[" + barrelName + "] Gateway não disponível. Nova tentativa em 5s...");
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }).start();
    }

    private static void startConsoleCommandThread(Registry registry, Barrel barrel, String barrelName) {
        new Thread(() -> {
            Scanner sc = new Scanner(System.in);
            while (true) {
                System.out.print("Comando ('show' para listar links, 'exit' para sair): ");
                String cmd = sc.nextLine().trim();
                if (cmd.equalsIgnoreCase("show")) {
                    barrel.printStoredLinks();
                    try {
                        int invertedSize = barrel.getInvertedIndex().size();
                        int incomingSize = barrel.getIncomingLinksMap().size();
                        System.out.println("\n [Resumo do índice]");
                        System.out.println(" - Entradas no invertedIndex : " + invertedSize);
                        System.out.println(" - Entradas em incomingLinks : " + incomingSize);
                        System.out.println(" - Total combinado : " + (invertedSize + incomingSize));
                    } catch (Exception e) {
                        System.err.println("Erro ao obter estatísticas do índice: " + e.getMessage());
                    }
                } else if (cmd.equalsIgnoreCase("exit")) {
                    try {
                        registry.unbind(barrelName);
                        UnicastRemoteObject.unexportObject(barrel, true);
                        System.out.println("[" + barrelName + "] Barrel removido do registry e encerrado.");
                    } catch (Exception ex) {
                        System.err.println("[" + barrelName + "] Erro ao encerrar: " + ex.getMessage());
                    }
                    System.exit(0);
                } else {
                    System.out.println("Comando desconhecido. Use 'show' ou 'exit'.");
                }
            }
        }).start();
    }
}
