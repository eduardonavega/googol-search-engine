package queue;

import java.rmi.NotBoundException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

import common.IRegistrar;

public class Registrar extends UnicastRemoteObject implements IRegistrar {

    private static final long serialVersionUID = 1L;

    private final transient Registry registry;

    public Registrar(Registry registry) throws RemoteException {
        super();
        this.registry = registry;
    }

    @Override
    public void rebind(String name, Remote object) throws RemoteException {
        registry.rebind(name, object);
        System.out.println("[Registrar] Registado: " + name);
    }

    @Override
    public void unbind(String name) throws RemoteException {
        try {
            registry.unbind(name);
            System.out.println("[Registrar] Removido: " + name);
        } catch (NotBoundException e) {
            System.out.println("[Registrar] Nome desconhecido: " + name);
        }
    }
}
