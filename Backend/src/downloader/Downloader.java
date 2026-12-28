package downloader;

import common.Config;
import common.PageData;
import common.RegistryAccess;
import common.RetryLogic;
import multicast.ReliableMulticast;
import queue.IQueue;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import common.IBarrel;
import java.util.ArrayList;
import java.net.InetAddress;

public class Downloader implements IDownloader {

    private static int nextId = 1;
    private static final int MAX_DOWNLOAD_ATTEMPTS = 3;

    final int id;
    private final String registryHost;
    private final int registryPort;

    private IQueue queue;
    private List<IBarrel> activeBarrels = new ArrayList<>();
    private ReliableMulticast multicast;
    private final Object barrelLock = new Object();
    private final Map<String, Integer> failedAttempts = new ConcurrentHashMap<>();

    public Downloader(IQueue queue, String registryHost, int registryPort) {
        super();
        this.queue = queue;
        this.registryHost = registryHost;
        this.registryPort = registryPort;
        this.id = (int) (ProcessHandle.current().pid() * 10 + nextId++);

        discoverBarrels(); // tenta encontrar barrels logo ao iniciar
        this.multicast = new ReliableMulticast(3, 2000, 10, 2);
    }

    // =================== API RMI (IDownloader) ===================

    @Override
    public void takeURL(String url) throws RemoteException {
        waitForActiveBarrels();
        System.out.println("[Downloader" + id + "] - Recebi URL para download: " + url);
        startDownloadAsync(url);
    }

    @Override
    public void notifyFinished() throws RemoteException {
        System.out.println("[Downloader" + id + "] - Download finished, notifying Queue...");
        try {
            RetryLogic.executeWithRetry(
                    3,
                    2000,
                    this::reconnectQueue,
                    () -> {
                        queue.notifyDownloaderAvailable(this);
                        return null;
                    }
            );
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Falha permanente ao notificar Queue: " + e.getMessage());
        }
    }

    @Override
    public void addBarrel(IBarrel newBarrel) throws RemoteException {
        synchronized (barrelLock) {
            try {
                if (newBarrel.isActive() && !activeBarrels.contains(newBarrel)) {
                    activeBarrels.add(newBarrel);
                    System.out.println("[Downloader" + id + "] - Novo barrel ativo registado dinamicamente: " + newBarrel);
                    barrelLock.notifyAll();
                } else if (!newBarrel.isActive()) {
                    System.out.println("[Downloader" + id + "] - Barrel recebido mas ainda inativo: " + newBarrel);
                }
            } catch (Exception e) {
                System.err.println("[Downloader" + id + "] - Erro ao validar barrel no callback: " + e.getMessage());
            }
        }
    }

    // =================== Fluxo principal de download ===================

    private void startDownloadAsync(String url) {
        new Thread(() -> processUrl(url)).start();
    }

    private void processUrl(String url) {
        try {
            if (isUnsupportedFileType(url)) {
                System.out.println("[Downloader" + id + "] - URL não possui o formato permitido: " + url);
                notifyFinished();
                return;
            }

            if (alreadyVisited(url)) {
                System.out.println("[Downloader" + id + "] - URL já visitado anteriormente: " + url);
                notifyFinished();
                return;
            }

            Document document = fetchHtmlDocument(url);
            if (document == null) {
                requeueUrl(url);
                notifyFinished();
                return;
            }

            String title = document.title();
            String text = document.body().text();
            if (text.trim().isEmpty()) {
                System.out.println("[Downloader" + id + "] - Página vazia ignorada: " + url);
                notifyFinished();
                return;
            }

            List<String> words = extractWords(text);
            List<String> outgoingLinks = extractOutgoingLinks(document);
            PageData pageData = new PageData(url, title, words, outgoingLinks);

            sendToBarrels(pageData);
            enqueueOutgoingLinks(outgoingLinks);

            notifyFinished();
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Erro ao processar URL: " + url + ". Será re-adicionado à Queue.");
            try {
                requeueUrl(url);
                notifyFinished();
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    // =================== Passos do processamento da página ===================

    private boolean isUnsupportedFileType(String url) {
        return url.matches("(?i).*\\.(pdf|jpg|jpeg|png|gif|mp4|zip|rar|docx|xlsx|pptx|mp3)$");
    }

    private boolean alreadyVisited(String url) {
        if (activeBarrels.isEmpty()) {
            return false;
        }
        try {
            boolean visited = activeBarrels.getFirst().isUrlInBarrel(url);
            return visited;
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Erro ao contactar o Barrel: " + e.getMessage());
            safeAddURL(url);
            return true; // força saída do processamento desta URL
        }
    }

    private Document fetchHtmlDocument(String url) {
        try {
            System.out.println("[Downloader" + id + "] - Downloading: " + url);
            return Jsoup.connect(url).get();
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Erro ao obter HTML: " + e.getMessage());
            return null;
        }
    }

    private List<String> extractWords(String text) {
        return List.of(text.split("\\s+"));
    }

    private List<String> extractOutgoingLinks(Document doc) {
        Elements links = doc.select("a[href]");
        return links.stream()
                .map(link -> link.absUrl("href"))
                .filter(href -> !href.isEmpty())
                .collect(Collectors.toList());
    }

    private void sendToBarrels(PageData data) throws RemoteException {
        if (activeBarrels.isEmpty()) {
            System.err.println("[Downloader" + id + "] - Nenhum Barrel ativo disponível. URL será re-adicionado à Queue.");
            safeAddURL(data.getUrl());
            return;
        }

        System.out.println("\n[Downloader" + id + "] - A enviar página para os Barrels (via multicast lógico)...");
        System.out.println("URL: " + data.getUrl());
        System.out.println("Título: " + data.getTitle());
        System.out.println("Palavras: " + data.getWords().size());
        System.out.println("Links encontrados: " + data.getOutgoingLinks().size());

        List<IBarrel> failedBarrels = multicast.multicastToBarrels(activeBarrels, data);
        if (!failedBarrels.isEmpty()) {
            activeBarrels.removeAll(failedBarrels);
            System.err.println("[Downloader" + id + "] - Removidos " + failedBarrels.size()
                    + " barrels inativos da lista. Barrels ativos: " + activeBarrels.size());
        }
    }

    private void enqueueOutgoingLinks(List<String> outgoingLinks) {
        if (outgoingLinks.isEmpty()) {
            return;
        }
        if (outgoingLinks.size() == 1) {
            safeAddURL(outgoingLinks.getFirst());
            System.out.println("[Downloader" + id + "] - Adicionado 1 novo URL à Queue.");
        } else {
            safeAddURLs(outgoingLinks);
            System.out.println("[Downloader" + id + "] - Adicionados " + outgoingLinks.size() + " novos URLs à Queue.");
        }
    }

    private void requeueUrl(String url) {
        int attempts = failedAttempts.merge(url, 1, Integer::sum);
        if (attempts >= MAX_DOWNLOAD_ATTEMPTS) {
            failedAttempts.remove(url);
            System.err.println("[Downloader" + id + "] - URL abandonado após " + attempts + " tentativas: " + url);
            return;
        }
        safeAddURL(url);
    }

    // =================== Interação com a Queue (com RetryLogic) ===================

    private void safeAddURL(String url) {
        try {
            RetryLogic.executeWithRetry(
                    3,
                    2000,
                    this::reconnectQueue,
                    () -> {
                        queue.addURL(url);
                        return null;
                    }
            );
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Falha permanente ao adicionar URL à Queue: " + e.getMessage());
        }
    }

    private void safeAddURLs(List<String> urls) {
        try {
            RetryLogic.executeWithRetry(
                    3,
                    2000,
                    this::reconnectQueue,
                    () -> {
                        queue.addURLs(urls);
                        return null;
                    }
            );
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Falha permanente ao adicionar múltiplos URLs à Queue: " + e.getMessage());
        }
    }

    private boolean reconnectQueue() {
        try {
            System.out.println("[Downloader" + id + "] - Tentando reconectar à Queue...");
            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);
            IQueue newQueue = (IQueue) registry.lookup("URLQueueInterface");
            this.queue = newQueue;
            System.out.println("[Downloader" + id + "] - Reconectado à Queue com sucesso!");
            return true;
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Falha ao reconectar à Queue: " + e.getMessage());
            return false;
        }
    }

    // =================== Gestão de barrels ===================

    private void waitForActiveBarrels() {
        synchronized (barrelLock) {
            while (activeBarrels.isEmpty()) {
                System.out.println("[Downloader" + id + "] - Nenhum barrel ativo. Aguardando...");
                try {
                    barrelLock.wait();
                } catch (InterruptedException ignored) {
                }
            }
        }
    }

    private void discoverBarrels() {
        try {
            Registry registry = LocateRegistry.getRegistry(registryHost, registryPort);
            String[] boundNames = registry.list();
            List<IBarrel> discovered = new ArrayList<>();

            for (String bound : boundNames) {
                if (bound.startsWith("Barrel")) {
                    try {
                        IBarrel barrel = (IBarrel) registry.lookup(bound);
                        if (barrel.isActive()) {
                            discovered.add(barrel);
                            System.out.println("[Downloader" + id + "] - Ligado a " + bound + " (ativo).");
                        } else {
                            System.out.println("[Downloader" + id + "] - Ignorado " + bound + " (inativo).");
                        }
                    } catch (RemoteException e) {
                        System.err.println("[Downloader" + id + "] - Falha ao contactar " + bound + ": " + e.getMessage());
                    }
                }
            }

            activeBarrels = discovered;
            if (activeBarrels.isEmpty()) {
                System.out.println("[Downloader" + id + "] - Nenhum Barrel ativo encontrado. Aguardando callback...");
            } else {
                System.out.println("[Downloader" + id + "] - Barrels ativos encontrados: " + activeBarrels.size());
            }
        } catch (Exception e) {
            System.err.println("[Downloader" + id + "] - Erro na descoberta de Barrels: " + e.getMessage());
        }
    }

    // =================== main (inalterado no comportamento) ===================

    public static void main(String[] args) {
        try {

            // args[0]: onde está o Registry + Queue.
            // args[1]: em que porta está esse Registry.
            // args[2]: qual o IP público que o RMI deve anunciar para o stub do Downloader.

            String serverIP = args.length > 0 ? args[0] : Config.get("registry.host", "localhost");
            int port = args.length > 1 ? Integer.parseInt(args[1]) : Config.getInt("registry.port", 1099);


            String myPublicIP;
            if (args.length > 2) {
                myPublicIP = args[2];
            } else {
                myPublicIP = InetAddress.getLocalHost().getHostAddress();
            }

            System.setProperty("java.rmi.server.hostname", myPublicIP);
            System.out.println("[INFO] RMI hostname definido como: " + myPublicIP);

            Registry registry = LocateRegistry.getRegistry(serverIP, port);
            IQueue queue = (IQueue) registry.lookup("URLQueueInterface");

            Downloader downloader = new Downloader(queue, serverIP, port);
            IDownloader stub = (IDownloader) UnicastRemoteObject.exportObject(downloader, 0);

            String downloaderName = "Downloader" + downloader.id;
            RegistryAccess.rebind(registry, downloaderName, stub);
            System.out.println("[Downloader" + downloader.id + "] - Registado no RMI Registry remoto como '" + downloaderName + "'.");

            queue.registerDownloader(stub, downloader.id);
            System.out.println("[Downloader" + downloader.id + "] - Registado na Queue e pronto para receber URLs.");

            synchronized (Downloader.class) {
                Downloader.class.wait();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}