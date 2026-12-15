package marinefish.shared;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class Wire {

    private static final int MAX_LENGTH = 16 * 1024 * 1024;

    public static void write(DataOutputStream out, String text) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_LENGTH) {
            throw new IOException("消息太长");
        }
        out.writeInt(data.length);
        out.write(data);
        out.flush();
    }

    public static String read(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_LENGTH) {
            throw new IOException("消息长度不对: " + length);
        }
        byte[] data = new byte[length];
        in.readFully(data);
        return new String(data, StandardCharsets.UTF_8);
    }
}