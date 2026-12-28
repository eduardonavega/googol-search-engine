package pt.googol.googol_web.rmi;

import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import common.Config;
import common.RetryLogic;
import common.IGateway;
import jakarta.annotation.PostConstruct;


@Service
public class RmiGatewayClient {

    private IGateway gateway;
    private String host;
    private int port;

    @PostConstruct
    public void init() {
        // lê do config.properties; se não existir, usa localhost/1099
        host = Config.get("gateway.host", "localhost");
        port = Config.getInt("gateway.port", 1099);
        connect();
    }

    private void connect() {
        try {
            Registry registry = LocateRegistry.getRegistry(host, port);
            gateway = (IGateway) registry.lookup("Gateway");
            System.out.println("[Web] Conectado à Gateway RMI em " + host + ":" + port);
        } catch (RemoteException | NotBoundException e) {
            System.err.println("[Web] Falha ao conectar à Gateway: " + e.getMessage());
            gateway = null;
        }
    }

    private boolean attemptReconnection() {
        connect();
        return gateway != null;
    }

    public String indexURL(String url) throws Exception {
        return RetryLogic.executeWithRetry(
                5,
                1000,
                this::attemptReconnection,
                () -> {
                    if (gateway == null) {
                        throw new RemoteException("Gateway RMI não inicializada");
                    }
                    return gateway.indexURL(url);
                }
        );
    }

    public Map<String, String> search(List<String> terms) throws Exception {
        return RetryLogic.executeWithRetry(
                5,
                1000,
                this::attemptReconnection,
                () -> {
                    if (gateway == null) {
                        throw new RemoteException("Gateway RMI não inicializada");
                    }
                    return gateway.search(terms);
                }
        );
    }

    public List<String> getIncomingLinks(String url) throws Exception {
        return RetryLogic.executeWithRetry(
                5,
                1000,
                this::attemptReconnection,
                () -> {
                    if (gateway == null) {
                        throw new RemoteException("Gateway RMI não inicializada");
                    }
                    return gateway.getIncomingLinks(url);
                }
        );
    }

    public String getSystemStats() throws Exception {
        return RetryLogic.executeWithRetry(
                5,
                1000,
                this::attemptReconnection,
                () -> {
                    if (gateway == null) {
                        throw new RemoteException("Gateway RMI não inicializada");
                    }
                    return gateway.getSystemStats();
                }
        );
    }
}
