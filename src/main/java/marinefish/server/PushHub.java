package marinefish.server;

import marinefish.shared.Wire;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class PushHub {

    private final List<DataOutputStream> clients = new ArrayList<>();

    public synchronized void register(DataOutputStream out) {
        clients.add(out);
        System.out.println("[PushHub] 长连接注册，当前在线=" + clients.size());
    }

    public synchronized void unregister(DataOutputStream out) {
        if (clients.remove(out)) {
            System.out.println("[PushHub] 长连接断开，当前在线=" + clients.size());
        }
    }

    public void broadcast(String message) {
        List<DataOutputStream> copy;
        synchronized (this) {
            copy = new ArrayList<>(clients);
        }

        for (DataOutputStream out : copy) {
            try {
                Wire.write(out, message);
            } catch (IOException e) {
                unregister(out);
            }
        }
        System.out.println("[PushHub] 广播: " + message);
    }
}