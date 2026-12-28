package common;

import java.rmi.NotBoundException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.rmi.registry.Registry;

public final class RegistryAccess {

    private RegistryAccess() {
    }

    public static void rebind(Registry registry, String name, Remote object) throws RemoteException {
        findRegistrar(registry).rebind(name, object);
    }

    public static void unbind(Registry registry, String name) throws RemoteException {
        findRegistrar(registry).unbind(name);
    }

    private static IRegistrar findRegistrar(Registry registry) throws RemoteException {
        try {
            return (IRegistrar) registry.lookup(IRegistrar.NAME);
        } catch (NotBoundException e) {
            throw new RemoteException("Registrar is not available", e);
        }
    }
}
