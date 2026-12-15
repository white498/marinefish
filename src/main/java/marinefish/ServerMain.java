package marinefish;

import marinefish.server.FishServer;
import marinefish.server.FishServerWire;
import marinefish.server.PushHub;
import marinefish.server.SharedStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 服务端入口。
 * 用法：java marinefish.ServerMain [端口] [数据目录]
 * 默认端口 63042，默认目录 ./server-data
 */
public class ServerMain {

    public static void main(String[] args) throws Exception {

        int port = 63042;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }

        String directory = "server-data";
        if (args.length > 1) {
            directory = args[1];
        }

        Path dataDir = Paths.get(directory);

        Files.createDirectories(dataDir);

        Path dataFile = dataDir.resolve("fish-data.txt");
        Path receiptFile = dataDir.resolve("fish-receipts.txt");

        SharedStore store = new SharedStore(dataFile, receiptFile);
        PushHub pushHub = new PushHub();
        FishServerWire wire = new FishServerWire(store, pushHub);
        FishServer server = new FishServer(port, wire, pushHub);

        server.start();
    }
}