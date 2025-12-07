package client;

import common.RetryLogic;
import gateway.IGateway;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.*;
import java.util.regex.Pattern;

public class Client {

    private static final int RETRY_LIMIT = 5;
    private static final long RETRY_DELAY_MS = 1000;
    private static String[] GATEWAY_HOSTS = {"localhost"}; 
    private static int GATEWAY_PORT = 1099;
    private static IGateway gateway = null;

    private static List<String> searchResults = new ArrayList<>();
    private static Map<String, String> resultDescriptions = new HashMap<>();
    private static List<String> incomingLinks = new ArrayList<>();

    

    public static void main(String[] args) {
        // args[0] = host principal, args[1] = porta (opcional), args[2] = host backup (opcional)
        if (args.length > 0) {
            String mainHost = args[0];
            int port = args.length > 1 ? Integer.parseInt(args[1]) : 1099;
            String backupHost = args.length > 2 ? args[2] : null;

            GATEWAY_PORT = port;
            if (backupHost != null) {
                GATEWAY_HOSTS = new String[] { mainHost, backupHost };
            } else {
                GATEWAY_HOSTS = new String[] { mainHost };
            }
        } else {
            // sem argumentos, mantém o comportamento atual
            GATEWAY_HOSTS = new String[] { "localhost", "backupGateway" };
            GATEWAY_PORT = 1099;
        }

        if (connectToGateway()) {
            runMainMenu();
        } else {
            printError("Não foi possível conectar à Gateway.");
        }
    }

    private static boolean connectToGateway() {
        for (int attempt = 0; attempt < RETRY_LIMIT; attempt++) {
            for (String host : GATEWAY_HOSTS) {
                try {
                    Registry registry = LocateRegistry.getRegistry(host, GATEWAY_PORT);
                    gateway = (IGateway) registry.lookup("Gateway");
                    printInfo("Conectado à Gateway em " + host + ":" + GATEWAY_PORT);
                    return true;
                } catch (RemoteException | NotBoundException e) {
                    printError("Falha ao conectar à Gateway em " + host + ": " + e.getMessage());
                }
            }
            sleep(RETRY_DELAY_MS);
        }
        return false;
    }

    private static boolean attemptReconnection() {
        printInfo("Tentando reconectar à Gateway...");
        boolean connected = connectToGateway();
        printInfo(connected ? "Reconexão bem-sucedida!" : "Falha ao reconectar à Gateway.");
        return connected;
    }

    private static void runMainMenu() {
        Scanner scanner = new Scanner(System.in);
        while (true) {
            printMenuOptions();
            int userOption = readIntegerInput(scanner, "Opção: ");
            switch (userOption) {
                case 1: 
                    handleIndexPage(scanner);
                    break;
                case 2:
                    handleSearchPages(scanner);
                    break;
                case 3:
                    handleConsultIncomingLinks(scanner);
                    break;
                case 4:
                    handleGetSystemStats();
                    break;
                case 5:
                    printInfo("Saindo...");
                    return;
                default:
                    printError("Opção inválida. Por favor insira um número entre 1 e 5.");
            }
        }
    }

    private static void printMenuOptions() {
        System.out.println("\n=== Menu principal ===");
        System.out.println("1 - Adicionar URL para indexação");
        System.out.println("2 - Procurar páginas por termos");
        System.out.println("3 - Ver páginas que apontam para um URL");
        System.out.println("4 - Consultar estatísticas do sistema");
        System.out.println("5 - Terminar aplicação");
    }

    private static int readIntegerInput(Scanner scanner, String prompt) {
        System.out.print(prompt);
        try {
            return Integer.parseInt(scanner.nextLine().trim());
        } catch (NumberFormatException e) {
            printError("Entrada inválida. Por favor insira um número.");
            return -1;
        }
    }

    private static void handleIndexPage(Scanner scanner) {
        String pageUrl = readStringInput(scanner, "Digite o URL a indexar: ");
        if (!isValidURL(pageUrl)) {
            printError("URL inválido.");
            return;
        }
        try {
            String response = RetryLogic.executeWithRetry(
                RETRY_LIMIT,
                RETRY_DELAY_MS,
                Client::attemptReconnection,
                () -> gateway.indexURL(pageUrl)
            );
            printInfo(response);
        } catch (Exception e) {
            printError("Erro ao indexar URL: " + e.getMessage());
        }
    }

    private static void handleSearchPages(Scanner scanner) {
        String query = readStringInput(scanner, "Digite o termo de pesquisa: ");
        if (gateway == null) {
            printError("Gateway não está conectada.");
            return;
        }
        try {
            List<String> terms = Arrays.asList(query.trim().split("\\s+"));
            Map<String, String> results = gateway.search(terms);
            if (results == null || results.isEmpty()) {
                printInfo("Nenhum resultado encontrado.");
                return;
            }
            searchResults = new ArrayList<>(results.keySet());
            resultDescriptions = results;
            showPagedResults(searchResults, resultDescriptions, "pesquisa");
        } catch (RemoteException e) {
            printError("Erro ao realizar a pesquisa: " + e.getMessage());
        }
    }

    private static void handleConsultIncomingLinks(Scanner scanner) {
        String pageUrl = readStringInput(scanner, "Digite o URL para verificar links: ");
        try {
            List<String> links = RetryLogic.executeWithRetry(
                RETRY_LIMIT,
                RETRY_DELAY_MS,
                Client::attemptReconnection,
                () -> gateway.getIncomingLinks(pageUrl));

            if (links == null || links.isEmpty()) {
                printInfo("Nenhum link encontrado.");
                return;
            }
            incomingLinks = links;
            showPagedResults(incomingLinks, null, "links");
        } catch (Exception e) {
            printError("Erro ao consultar links: " + e.getMessage());
        }
    }

    private static void handleGetSystemStats() {
        try {
            String stats = RetryLogic.executeWithRetry(
                RETRY_LIMIT,
                RETRY_DELAY_MS,
                Client::attemptReconnection,
                () -> gateway.getSystemStats()
            );
            printInfo(stats);
        } catch (Exception e) {
            printError("Erro ao obter estatísticas: " + e.getMessage());
        }
    }

    private static void showPagedResults(List<String> results, Map<String, String> descriptions, String resultType) {
        Scanner scanner = new Scanner(System.in);
        int totalResults = results.size();
        int pageSize = 10;
        int currentPage = 0;
        while (true) {
            int startIdx = currentPage * pageSize;
            int endIdx = Math.min(startIdx + pageSize, totalResults);
            List<String> page = results.subList(startIdx, endIdx);

            System.out.printf("\n=== Resultados %s (%d a %d de %d) ===\n", resultType, startIdx + 1, endIdx, totalResults);
            for (String item : page) {
                if (descriptions != null) {
                    System.out.println("URL: " + item + " | " + descriptions.get(item));
                } else {
                    System.out.println(item);
                }
            }
            System.out.println("\n1 - Próxima página | 2 - Página anterior | 3 - Voltar ao menu");
            String option = readStringInput(scanner, "Opção: ");
            if (option.equals("1")) {
                if (endIdx < totalResults) currentPage++;
                else printError("Não há mais páginas.");
            } else if (option.equals("2")) {
                if (currentPage > 0) currentPage--;
                else printError("Já está na primeira página.");
            } else if (option.equals("3")) {
                break;
            } else {
                printError("Entrada inválida. Escolha 1, 2 ou 3.");
            }
        }
    }

    private static String readStringInput(Scanner scanner, String prompt) {
        System.out.print(prompt);
        return scanner.nextLine().trim();
    }

    private static boolean isValidURL(String url) {
        String regex = "^(https?|ftp)://[^\\s/$.?#].\\S*$";
        return Pattern.compile(regex).matcher(url).matches();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static void printInfo(String message) {
        System.out.println("[INFO] " + message);
    }

    private static void printError(String message) {
        System.err.println("[ERRO] " + message);
    }
}
