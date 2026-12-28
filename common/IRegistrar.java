package common;

import java.rmi.Remote;
import java.rmi.RemoteException;

public interface IRegistrar extends Remote {

    String NAME = "Registrar";

    void rebind(String name, Remote object) throws RemoteException;

    void unbind(String name) throws RemoteException;
}
