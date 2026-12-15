package marinefish;

import marinefish.shared.Wire;
import java.io.*;
import java.net.Socket;

public class AddTest {
    public static void main(String[] args) throws Exception {
        try (Socket s = new Socket("127.0.0.1", 63042);
             DataOutputStream out = new DataOutputStream(s.getOutputStream());
             DataInputStream in = new DataInputStream(s.getInputStream())) {
            String req = "ADD|req-readonly-" + System.currentTimeMillis()
                    + "|F0002|真鲷|Pagrus major|鲷科|礁区|100.0||";
            Wire.write(out, req);
            System.out.println(Wire.read(in));
        }
    }
}