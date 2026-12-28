package queue;

import java.net.InetAddress;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import common.Config;
import common.IRegistrar;
import downloader.IDownloader;

/**
 * Implementação da fila de URLs (URLQueue).
 *
 * Responsabilidades:
 *  - Guardar URLs pendentes a serem processadas.
 *  - Registar downloaders e gerir a sua disponibilidade.
 *  - Atribuir URLs a downloaders disponíveis de forma síncrona e thread-safe.
 *
 * Secções críticas:
 *  - Todos os métodos públicos RMI são synchronized, garantindo exclusão mútua
 *    sobre as estruturas partilhadas: urlQueue, downloaderById e availableDownloaderIds.
 */
public class URLQueue implements IQueue {

    /** Fila de URLs pendentes para processamento. */
    private final Queue<String> urlQueue = new LinkedList<>();

    /** Mapa id -> stub remoto do downloader registado. */
    private final Map<Integer, IDownloader> downloaderById = new HashMap<>();

    /** Fila de IDs de downloaders que estão atualmente livres para receber trabalho. */
    private final Queue<Integer> availableDownloaderIds = new LinkedList<>();

    @Override
    public synchronized void addURL(String url) throws RemoteException {
        if (url == null || url.isBlank()) return;
        urlQueue.add(url);
        System.out.println("[Queue] URL adicionada: " + url);

        // Região crítica: manipula urlQueue e availableDownloaderIds.
        assignWorkIfPossible();
    }

    @Override
    public synchronized void addURLs(List newUrls) throws RemoteException {
        int added = 0;
        for (Object newUrl : newUrls) {
            String url = String.valueOf(newUrl);
            if (newUrl != null && !url.isBlank()) {
                urlQueue.add(url);
                added++;
            }
        }
        System.out.println("[Queue] URLs adicionadas: " + added);

        // Região crítica: manipula urlQueue e availableDownloaderIds.
        assignWorkIfPossible();
    }

    @Override
    public synchronized int getQueueSize() throws RemoteException {
        return urlQueue.size();
    }

    @Override
    public synchronized String getNextURL() throws RemoteException {
        // Mantém compatibilidade, embora normalmente seja a própria queue a atribuir URLs.
        return urlQueue.poll();
    }

    @Override
    public synchronized void registerDownloader(IDownloader downloader, int id) throws RemoteException {
        downloaderById.put(id, downloader);
        availableDownloaderIds.add(id);
        System.out.println("[Queue] Downloader " + id + " registado e marcado como disponível.");

        // Região crítica: novo downloader livre, tentar atribuir trabalho.
        assignWorkIfPossible();
    }

    @Override
    public synchronized void notifyDownloaderAvailable(IDownloader downloader) throws RemoteException {
        int id = getIdFromStub(downloader);
        if (id != -1) {
            availableDownloaderIds.add(id);
            System.out.println("[Queue] Downloader " + id + " ficou disponível novamente.");

            // Região crítica: downloader ficou livre, tentar atribuir trabalho.
            assignWorkIfPossible();
        } else {
            System.err.println("[Queue] Downloader desconhecido (stub não registado).");
        }
    }

    /**
     * Procura o ID de um downloader a partir do seu stub remoto.
     * Mantém o comportamento original (usa equals para comparar stubs).
     */
    private int getIdFromStub(IDownloader stub) {
        return downloaderById.entrySet().stream()
                .filter(entry -> entry.getValue().equals(stub))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(-1);
    }

    /**
     * Região crítica: atribui URLs a downloaders enquanto existirem
     * URLs em fila e downloaders disponíveis.
     */

    private synchronized void assignWorkIfPossible() {
        while (!urlQueue.isEmpty() && !availableDownloaderIds.isEmpty()) {
            int downloaderId = availableDownloaderIds.poll();
            IDownloader downloader = downloaderById.get(downloaderId);
            String nextUrl = urlQueue.poll();

            if (downloader == null) {
                System.err.println("[Queue] Downloader " + downloaderId + " não encontrado. Recolocando URL na fila.");
                urlQueue.add(nextUrl);
                continue;
            }

            sendUrlToDownloader(downloaderId, downloader, nextUrl);
        }
    }

    /**
     * Envia uma URL específica para um downloader concreto.
     *
     * Em caso de falha remota:
     *  - A URL é recolocada na fila para não ser perdida.
     *  - É feito log informativo com a mensagem da exceção.
     *
     * Objetivo: concentrar logs e tratamento de RemoteException num único ponto.
     */
    private void sendUrlToDownloader(int downloaderId, IDownloader downloader, String url) {
        try {
            System.out.println("[Queue] Atribuído URL ao Downloader " + downloaderId + ": " + url);
            downloader.takeURL(url);
        } catch (RemoteException e) {
            System.err.println("[Queue] Falha ao contactar Downloader " + downloaderId + ": " + e.getMessage());
            // Downloader pode estar em falha; a URL é devolvida à fila.
            synchronized (this) {
                downloaderById.remove(downloaderId);
                urlQueue.add(url);
            }
        }
    }

    /** Método utilitário para inspeção manual da fila a partir da consola. */
    public synchronized void printAllURLs() throws RemoteException {
        if (urlQueue.isEmpty()) {
            System.out.println("[Queue] Fila vazia.");
        } else {
            urlQueue.forEach(u -> System.out.println("[Queue] " + u));
        }
    }

    public static void main(String[] args) {
        try {
            String hostIP = args.length > 0 ? args[0] : InetAddress.getLocalHost().getHostAddress();
            int port = args.length > 1 ? Integer.parseInt(args[1]) : Config.getInt("registry.port", 1099);
            System.setProperty("java.rmi.server.hostname", hostIP);


            URLQueue queue = new URLQueue();
            Registry registry = LocateRegistry.createRegistry(port);
            IQueue stub = (IQueue) UnicastRemoteObject.exportObject(queue, 0);
            registry.rebind(IRegistrar.NAME, new Registrar(registry));
            registry.rebind("URLQueueInterface", stub);

            System.out.println("Queue pronta em " + hostIP + ":" + port);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    System.out.println("\nShutting down Queue...");
                    UnicastRemoteObject.unexportObject(queue, true);
                    System.out.println("Queue stopped.");
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }));

            System.out.println("Serviço em execução. Pressione Ctrl+C para parar.");
           
            try {
                Thread.currentThread().join();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }   


        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}