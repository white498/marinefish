package marinefish.server;

import marinefish.shared.Wire;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 管理聊天长连接。
 * 普通请求连接问完就关；聊天广播通过长连接推送。
 */
public class PushHub {

    private final List<DataOutputStream> clients = new ArrayList<DataOutputStream>();

    public synchronized void register(DataOutputStream out) {
        clients.add(out);
        System.out.println("[PushHub] 新长连接，当前在线: " + clients.size());
    }

    public synchronized void unregister(DataOutputStream out) {
        clients.remove(out);
        System.out.println("[PushHub] 长连接断开，当前在线: " + clients.size());
    }

    public void broadcast(String message) {
        List<DataOutputStream> copy;
        synchronized (this) {
            copy = new ArrayList<DataOutputStream>(clients);
        }

        for (DataOutputStream out : copy) {
            try {
                Wire.write(out, message);
            } catch (IOException e) {
                unregister(out);
            }
        }
    }
}