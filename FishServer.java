package marinefish.server;

import marinefish.shared.Wire;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FishServer {

    private final int port;
    private final FishServerWire wire;
    private final PushHub pushHub;
    private final ExecutorService pool = Executors.newFixedThreadPool(16);

    public FishServer(int port, FishServerWire wire, PushHub pushHub) {
        this.port = port;
        this.wire = wire;
        this.pushHub = pushHub;
    }

    public void start() throws IOException {
        ServerSocket server = new ServerSocket(port);
        System.out.println("[Server] 已启动，端口 " + port);

        while (true) {
            final Socket socket = server.accept();
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    handleConnection(socket);
                }
            });
        }
    }

    private void handleConnection(Socket socket) {
        DataInputStream in = null;
        DataOutputStream out = null;
        boolean isPush = false;

        try {
            socket.setSoTimeout(5000);
            in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            String request = Wire.read(in);
            System.out.println("[Server] 收到连接消息: " + abbreviate(request));

            // 长连接注册
            if (request.startsWith("PUSH|OPEN")) {
                isPush = true;
                socket.setSoTimeout(0);
                pushHub.register(out);
                return; // 不关闭连接，输出流由 PushHub 持有
            }

            // 普通请求：一问一答
            String response = wire.handle(request);
            Wire.write(out, response);
            System.out.println("[Server] 返回响应: " + abbreviate(response));

        } catch (SocketTimeoutException e) {
            System.out.println("[Server] 读写超时");
        } catch (EOFException e) {
            // 客户端关闭
        } catch (SocketException e) {
            System.out.println("[Server] Socket 异常: " + e.getMessage());
        } catch (IOException e) {
            System.out.println("[Server] 连接异常: " + e.getMessage());
        } finally {
            // 长连接不能在这里关，否则推送失效
            if (!isPush) {
                try {
                    if (socket != null) socket.close();
                } catch (IOException ignore) {}
            }
        }
    }

    private static String abbreviate(String s) {
        String one = s.replace("\n", " ");
        return one.length() > 120 ? one.substring(0, 120) + "..." : one;
    }
}