package barrel;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.net.InetAddress;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;

import common.Config;
import common.PageData;
import common.RegistryAccess;
import downloader.IDownloader;
import common.IGateway;
import common.IBarrel;



// Implementação de um Barrel (nó de armazenamento).
// Cada barrel mantém um índice invertido local e o grafo de incoming links,
// podendo sincronizar o seu estado com outros barrels no arranque.


public class Barrel extends UnicastRemoteObject implements IBarrel, Serializable {

    private static final long serialVersionUID = 1L;

    /** Índice invertido: termo -> conjunto de URLs onde o termo ocorre. */
    private final Map<String, Set<String>> invertedIndex = new HashMap<>();

    /** Incoming links: URL -> conjunto de URLs que apontam para ela. */
    private final Map<String, Set<String>> incomingLinksIndex = new HashMap<>();

    /** URL -> citação curta */
    private final Map<String, String> urlSnippets = new HashMap<>();


    /** Nome lógico deste barrel (ex.: "Barrel357094"). */
    private final String name;

    /** Indica se este barrel já está operacional (aceita storePage). */
    private boolean active = false;

    public Barrel(String name) throws RemoteException {
        super();
        this.name = name;            
        loadFromDiskIfExists();      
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
            System.out.println("[" + name + "] Em modo read-only. Ignorando storePage().");
            return;
        }

        String url = page.getUrl();

        // palavras
        for (Object wordObj : page.getWords()) {
            String word = String.valueOf(wordObj);
            invertedIndex
                    .computeIfAbsent(word.toLowerCase(), k -> new HashSet<>())
                    .add(url);
        }

        // outgoing links
        for (Object linkObj : page.getOutgoingLinks()) {
            String outgoingLink = String.valueOf(linkObj);
            incomingLinksIndex
                    .computeIfAbsent(outgoingLink, k -> new HashSet<>())
                    .add(url);
        }

        // citação curta
        if (page.getSnippet() != null) {
            urlSnippets.put(url, page.getSnippet());
        } else {
            urlSnippets.put(url, page.getTitle()); // fallback
        }

        System.out.println("[" + name + "] Página armazenada: " + url);
        saveToDisk();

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
                if (boundName.startsWith("Barrel") && !boundName.equals(name)) {
                    try {
                        IBarrel otherBarrel = (IBarrel) registry.lookup(boundName);

                        // Só copia de barrels que se apresentam como ativos
                        if (!otherBarrel.isActive()) {
                            continue;
                        }

                        System.out.println("[" + name + "] Encontrado barrel ativo: " + boundName);
                        System.out.println("[" + name + "] Copiando índice de " + boundName + "...");

                        copyIndexFrom(otherBarrel);

                        synchronized (this) {
                            active = true;
                        }

                        System.out.println("[" + name + "] Sincronização concluída. Agora ativo!");
                        notifyDownloadersActive(registry);
                        System.out.println("[" + name + "] Barrel totalmente operacional e pronto para receber páginas!");
                        return; // já sincronizou com um barrel ativo
                    } catch (RemoteException e) {
                        System.err.println("[" + name + "] Barrel " + boundName + " inativo/indisponível, ignorado.");
                    }
                }
            }

            // Se não encontrou nenhum barrel ativo → é o primeiro da rede
            System.out.println("[" + name + "] Primeiro barrel da rede. Marcado como ativo.");
            synchronized (this) {
                active = true;
            }
            notifyDownloadersActive(registry);
            System.out.println("[" + name + "] Barrel totalmente operacional e pronto para receber páginas!");

        } catch (Exception e) {
            System.err.println("[" + name + "] Erro na autodescoberta: " + e.getMessage());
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
            System.err.println("[" + name + "] Falha durante cópia de índice: " + e.getMessage());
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
                        System.out.println("[" + name + "] Notificado " + boundName + " sobre novo barrel ativo.");
                    } catch (Exception e) {
                        System.err.println("[" + name + "] Falha ao notificar " + boundName + ": " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[" + name + "] Erro ao notificar downloaders: " + e.getMessage());
        }
    }

    // Persistência do índice em ficheiro

    private File getStorageFile() {
        String dir = Config.get("barrel.storageDir", "barrel-data");
        File d = new File(dir);
        if (!d.exists()) d.mkdirs();
        return new File(d, name + ".ser");
    }

    @SuppressWarnings("unchecked")
    private synchronized void loadFromDiskIfExists() {
        File f = getStorageFile();
        if (!f.exists()) {
            System.out.println("[" + name + "] Nenhum ficheiro de índice encontrado (novo barrel).");
            return;
        }
        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(f))) {
            Map<String, Set<String>> loadedIndex = (Map<String, Set<String>>) ois.readObject();
            Map<String, Set<String>> loadedIncoming = (Map<String, Set<String>>) ois.readObject();
            Map<String, String> loadedSnippets = (Map<String, String>) ois.readObject();

            invertedIndex.clear();
            incomingLinksIndex.clear();
            urlSnippets.clear();

            invertedIndex.putAll(loadedIndex);
            incomingLinksIndex.putAll(loadedIncoming);
            urlSnippets.putAll(loadedSnippets);

            System.out.println("[" + name + "] Índice carregado de disco: " +
                    invertedIndex.size() + " entradas.");
        } catch (Exception e) {
            System.err.println("[" + name + "] Erro ao carregar índice de disco: " + e.getMessage());
        }
    }

    private synchronized void saveToDisk() {
        File f = getStorageFile();
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(f))) {
            oos.writeObject(invertedIndex);
            oos.writeObject(incomingLinksIndex);
            oos.writeObject(urlSnippets);

            System.out.println("[" + name + "] Índice guardado em disco (" + f.getAbsolutePath() + ").");
        } catch (Exception e) {
            System.err.println("[" + name + "] Erro ao guardar índice em disco: " + e.getMessage());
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
                    if (!results.containsKey(url)) {
                        String snippet = urlSnippets.getOrDefault(url, "Contém: " + term);
                        results.put(url, snippet);
                    }
                }
            }
        }
        return results;
    }


    @Override
    public synchronized boolean isUrlInBarrel(String url) throws RemoteException {
        // Mantém a semântica original: verifica se a URL aparece em algum conjunto de incomingLinksIndex.
        if (urlSnippets.containsKey(url)) return true;
        for (Set<String> origins : incomingLinksIndex.values()) {
            if (origins.contains(url)) {
                return true;
            }
        }
        return false;
    }

    // Impressão detalhada dos índices, para debug via consola. //
    public synchronized void printStoredLinks() {
        System.out.println("\n===== [" + name + "] LINKS NO ÍNDICE INVERTIDO =====");
        for (Map.Entry<String, Set<String>> entry : invertedIndex.entrySet()) {
            System.out.println("Palavra: " + entry.getKey());
            for (String url : entry.getValue()) {
                System.out.println(" - " + url);
            }
        }

        System.out.println("\n===== [" + name + "] LINKS RECEBIDOS (incomingLinksIndex) =====");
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

        return "=== Estatísticas de " + name + " ===\n"
                + "Tamanho do índice invertido: " + invertedSize + "\n"
                + "Número de entradas em incomingLinksIndex: " + incomingSize + "\n"
                + "Total combinado: " + total + "\n"
                + "Estado: " + status + "\n";
    }

    @Override
    public String toString() {
        return "[" + name + "]";
    }

    @Override
    public String getName() throws RemoteException {
        return name;
    }

    // Main: arranque e registo no registry + Gateway

    public static void main(String[] args) {
        try {

            String registryHost = args.length > 1 ? args[1] : Config.get("registry.host", "localhost");
            int registryPort = args.length > 2 ? Integer.parseInt(args[2]) : Config.getInt("registry.port", 1099);

            String localIP = System.getProperty("java.rmi.server.hostname",
                    InetAddress.getLocalHost().getHostAddress());
            System.setProperty("java.rmi.server.hostname", localIP);
            System.out.println("[INFO] RMI hostname definido como: " + localIP);

            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);

            String[] boundNames = registry.list(); // nomes já registados
            String name;

            if (args.length > 0) {
                // se o utilizador passar um nome, usas esse
                name = args[0];
            } else {
                // sem argumentos, escolhe automaticamente
                if (!java.util.Arrays.asList(boundNames).contains("Barrel1")) {
                    name = "Barrel1"; // primeiro
                } else {
                    // encontra o próximo número livre: Barrel2, Barrel3, ...
                    int i = 2;
                    while (java.util.Arrays.asList(boundNames).contains("Barrel" + i)) {
                        i++;
                    }
                    name = "Barrel" + i;
                }
            }

            System.out.println("[INFO] Nome escolhido para o Barrel: " + name);

            Barrel barrel = new Barrel(name);
            RegistryAccess.rebind(registry, name, barrel);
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

    private static void startGatewayRegistrationThread(Registry registry, Barrel barrel, String name) {
        new Thread(() -> {
            boolean registered = false;
            while (!registered) {
                try {
                    IGateway gateway = (IGateway) registry.lookup("Gateway");
                    gateway.registerBarrel(barrel);
                    System.out.println("[" + name + "] Barrel registado com sucesso na Gateway!");
                    registered = true;
                } catch (Exception e) {
                    System.out.println("[" + name + "] Gateway não disponível. Nova tentativa em 5s...");
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }).start();
    }

    private static void startConsoleCommandThread(Registry registry, Barrel barrel, String name) {
        new Thread(() -> {
            Scanner sc = new Scanner(System.in);
            while (true) {
                System.out.print("Comando ('show' para listar links, 'exit' para sair): ");
                if (!sc.hasNextLine()) return;
                String cmd = sc.nextLine().trim();
                if (cmd.equalsIgnoreCase("show")) {
                    barrel.printStoredLinks();
                    try {
                        int invertedSize = barrel.getInvertedIndex().size();
                        int incomingSize = barrel.getIncomingLinksMap().size();
                        System.out.println("\n [Resumo do índice]");
                        System.out.println(" - Entradas no invertedIndex : " + invertedSize);
                        System.out.println(" - Entradas em incomingLinksIndex : " + incomingSize);
                        System.out.println(" - Total combinado : " + (invertedSize + incomingSize));
                    } catch (Exception e) {
                        System.err.println("Erro ao obter estatísticas do índice: " + e.getMessage());
                    }
                } else if (cmd.equalsIgnoreCase("exit")) {
                    try {
                        RegistryAccess.unbind(registry, name);
                        UnicastRemoteObject.unexportObject(barrel, true);
                        System.out.println("[" + name + "] Barrel removido do registry e encerrado.");
                    } catch (Exception ex) {
                        System.err.println("[" + name + "] Erro ao encerrar: " + ex.getMessage());
                    }
                    System.exit(0);
                } else {
                    System.out.println("Comando desconhecido. Use 'show' ou 'exit'.");
                }
            }
        }).start();
    }
}
