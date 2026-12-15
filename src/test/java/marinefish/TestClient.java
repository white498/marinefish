package marinefish;

import marinefish.shared.Wire;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

/**
 * 模块 B 自测客户端。
 * 直接发协议文本，验证 SharedStore / FishServerWire 是否符合合同。
 */
public class TestClient {

    private static final String HOST = "127.0.0.1";
    private static final int PORT = 63042;

    public static void main(String[] args) throws Exception {

        System.out.println("===== 开始模块 B 测试 =====");

        // T1：LIST 空库（或已有数据）
        print("T1 LIST", send("LIST"));

        // T2：ADD 两条，第二条同 id 应 DUP_ID
        String add1 = "ADD|req-t2-1|F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|80.0||";
        String add2 = "ADD|req-t2-2|F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|80.0||";
        print("T2 ADD 第一次", send(add1));
        print("T2 ADD 重复编号", send(add2));

        // T5：同 requestId 重发 add1，应返回原回执且不重复插入
        print("T5 同 requestId 重发", send(add1));

        // T3：UPDATE 正确版本（当前是 1）
        String updOk = "UPDATE|req-t3|F0001|1|F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|90.0||";
        print("T3 UPDATE 正确版本", send(updOk));

        // T4：UPDATE 旧版本（仍传 1，应 VERSION）
        String updOld = "UPDATE|req-t4|F0001|1|F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|95.0||";
        print("T4 UPDATE 旧版本", send(updOld));

        // T11：UPDATE version 为负，应 BAD_ARGS
        String updNeg = "UPDATE|req-t11|F0001|-1|F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|95.0||";
        print("T11 UPDATE 负数版本", send(updNeg));

        // 验证 LIST 里大黄鱼体长已变 90.0 且版本 2
        print("LIST 验证结果", send("LIST"));

        // 非法列数：ADD 少字段，应 BAD_ARGS
        print("异常 ADD 列数不足", send("ADD|req-bad|F0002|只给两段"));

        // GET 不存在
        print("GET 不存在", send("GET|F9999"));

//        // DELETE 正确版本（当前 2）
//        print("DELETE 正确版本", send("DELETE|req-del|F0001|2"));
//
//        // 清理：再 DELETE 应 NOT_FOUND
//        print("DELETE 已删除", send("DELETE|req-del2|F0001|3"));

        System.out.println("===== 测试结束 =====");
    }

    private static String send(String text) throws IOException {
        try (Socket socket = new Socket(HOST, PORT);
             DataOutputStream out = new DataOutputStream(socket.getOutputStream());
             DataInputStream in = new DataInputStream(socket.getInputStream())) {

            Wire.write(out, text);
            return Wire.read(in);
        }
    }

    private static void print(String title, String response) {
        System.out.println("\n--- " + title + " ---");
        System.out.println(response);
    }
}