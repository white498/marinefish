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
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * TCP 服务端。
 * 用线程池处理连接。
 * 两种连接：
 * 1. 普通命令连接：读一条请求，回一条响应，关闭
 * 2. 长连接推送：第一条消息是 PUSH|OPEN，保持连接接收广播
 */
public class FishServer {

    private final int port;
    private final FishServerWire wire;
    private final PushHub pushHub;
    private final ThreadPoolExecutor pool;

    public FishServer(int port, FishServerWire wire, PushHub pushHub) {
        this.port = port;
        this.wire = wire;
        this.pushHub = pushHub;
        this.pool = (ThreadPoolExecutor) Executors.newFixedThreadPool(16);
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

        try {
            socket.setSoTimeout(5000);

            in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            String request = Wire.read(in);

            // 长连接注册
            if (request.equals("PUSH|OPEN")) {
                socket.setSoTimeout(0);
                pushHub.register(out);

                try {
                    while (socket.getInputStream().read() != -1) {
                        // 只等客户端断开
                    }
                } catch (IOException e) {
                    // 客户端断开
                } finally {
                    pushHub.unregister(out);
                }
                return;
            }

            String response = wire.handle(request);
            Wire.write(out, response);

        } catch (SocketTimeoutException e) {
            System.out.println("[Server] 读写超时");
        } catch (EOFException e) {
            // 客户端直接关闭
        } catch (SocketException e) {
            System.out.println("[Server] Socket 异常: " + e.getMessage());
        } catch (IOException e) {
            System.out.println("[Server] 连接异常: " + e.getMessage());
        } finally {
            try {
                if (socket != null) {
                    socket.close();
                }
            } catch (IOException ignore) {
            }
        }
    }
}