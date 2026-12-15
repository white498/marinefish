package marinefish.server;

import marinefish.model.Fish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务器共享资料仓库。
 * 作用：
 * 1. 保存全部记录（内存 + 文件）
 * 2. 每条记录有版本号，防止同时修改
 * 3. 保存 requestId 回执，断线重试不重复执行
 */
public class SharedStore {

    // 一条记录 = 数据 + 版本号
    public static class Record {
        private final Fish fish;
        private final int version;

        public Record(Fish fish, int version) {
            this.fish = fish;
            this.version = version;
        }

        public Fish getFish() { return fish; }
        public int getVersion() { return version; }
    }

    // 已经处理成功的 requestId -> 返回结果
    private final Map<String, String> receipts = new HashMap<String, String>();

    // 用 LinkedHashMap 保证顺序和文件里一致
    private final Map<String, Record> records = new LinkedHashMap<String, Record>();

    private final Path dataFile;
    private final Path receiptFile;

    // 所有写操作都要用这个锁，保证同一时间只有一个写
    private final Object lock = new Object();

    public SharedStore(Path dataFile, Path receiptFile) throws IOException {
        this.dataFile = dataFile;
        this.receiptFile = receiptFile;

        loadData();
        loadReceipts();
    }

    // 查询全部记录，返回一份拷贝
    public List<Record> listAll() {
        synchronized (lock) {
            return new ArrayList<Record>(records.values());
        }
    }

    // 查询单条
    public Record get(String id) {
        synchronized (lock) {
            return records.get(id);
        }
    }

    // 写操作统一入口
    public String mutate(String requestId, Mutation mutation) {
        synchronized (lock) {

            // 1. 如果这个请求已经成功过，直接返回旧结果
            if (receipts.containsKey(requestId)) {
                return receipts.get(requestId);
            }

            String response;
            try {
                // 2. 真正执行业务操作
                response = mutation.apply(this);
            } catch (BusinessException e) {
                // 失败的结果不保存
                return "ERR|" + e.getCode() + "|" + cleanMessage(e.getMessage());
            }

            try {
                // 3. 先保存到文件，成功后再记回执
                saveAll();
                receipts.put(requestId, response);
                saveReceipts();
            } catch (IOException e) {
                // 保存失败：重新读文件，恢复内存
                try {
                    loadData();
                } catch (IOException ignore) {
                }
                return "ERR|IO|" + cleanMessage("保存失败: " + e.getMessage());
            }

            return response;
        }
    }

    // 写操作的接口
    public interface Mutation {
        String apply(SharedStore store) throws BusinessException;
    }

    // 业务异常，带错误码
    public static class BusinessException extends Exception {
        private final String code;

        public BusinessException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }

    // ---------------- 以下方法只能在 mutate 的锁里调用 ----------------

    // 新增
    public String doAdd(String[] columns) throws BusinessException {
        Fish fish;
        try {
            fish = Fish.fromColumns(columns);
        } catch (Exception e) {
            throw new BusinessException("BAD_DATA", e.getMessage());
        }

        if (records.containsKey(fish.getId())) {
            throw new BusinessException("DUP_ID", "编号已经存在: " + fish.getId());
        }

        records.put(fish.getId(), new Record(fish, 1));
        return "OK|" + fish.getId() + "|1";
    }

    // 修改
    public String doUpdate(String id, int expectedVersion, String[] columns)
            throws BusinessException {

        if (expectedVersion < 0) {
            throw new BusinessException("BAD_ARGS", "版本号不能是负数");
        }

        Record current = records.get(id);
        if (current == null) {
            throw new BusinessException("NOT_FOUND", "记录不存在: " + id);
        }

        if (!id.equals(columns[0])) {
            throw new BusinessException("BAD_ARGS", "id 不一致");
        }

        if (current.getVersion() != expectedVersion) {
            throw new BusinessException("VERSION",
                    "记录已被别人改过，请刷新。当前版本 " + current.getVersion()
                            + "，提交版本 " + expectedVersion);
        }

        Fish fish;
        try {
            fish = Fish.fromColumns(columns);
        } catch (Exception e) {
            throw new BusinessException("BAD_DATA", e.getMessage());
        }

        int newVersion = current.getVersion() + 1;
        records.put(id, new Record(fish, newVersion));
        return "OK|" + id + "|" + newVersion;
    }

    // 删除
    public String doDelete(String id, int expectedVersion) throws BusinessException {

        if (expectedVersion < 0) {
            throw new BusinessException("BAD_ARGS", "版本号不能是负数");
        }

        Record current = records.get(id);
        if (current == null) {
            throw new BusinessException("NOT_FOUND", "记录不存在: " + id);
        }

        if (current.getVersion() != expectedVersion) {
            throw new BusinessException("VERSION",
                    "记录已被别人改过，请刷新。当前版本 " + current.getVersion()
                            + "，提交版本 " + expectedVersion);
        }

        records.remove(id);
        return "OK|" + id + "|DELETED";
    }

    // ---------------- 文件保存与读取 ----------------

    private void saveAll() throws IOException {
        StringBuilder builder = new StringBuilder();
        builder.append("#id|nameCn|latin|family|habitat|maxLengthCm|note|source|version\n");

        for (Record record : records.values()) {
            builder.append(record.getFish().toColumns());
            builder.append("|");
            builder.append(record.getVersion());
            builder.append("\n");
        }

        writeFileSafely(dataFile, builder.toString());
    }

    private void loadData() throws IOException {
        records.clear();

        if (!Files.exists(dataFile)) {
            return;
        }

        List<String> lines = Files.readAllLines(dataFile, StandardCharsets.UTF_8);
        int lineNumber = 0;

        for (String line : lines) {
            lineNumber++;

            if (line.trim().isEmpty() || line.startsWith("#")) {
                continue;
            }

            String[] fields = line.split("\\|", -1);
            if (fields.length != 9) {
                throw new IOException("第 " + lineNumber + " 行应该是 9 列");
            }

            try {
                String[] fishColumns = new String[8];
                for (int i = 0; i < 8; i++) {
                    fishColumns[i] = fields[i];
                }

                Fish fish = Fish.fromColumns(fishColumns);
                int version = Integer.parseInt(fields[8]);

                if (version < 1) {
                    throw new IOException("版本号必须大于 0");
                }

                records.put(fish.getId(), new Record(fish, version));
            } catch (Exception e) {
                throw new IOException("第 " + lineNumber + " 行数据有问题: " + e.getMessage());
            }
        }
    }

    private void saveReceipts() throws IOException {
        StringBuilder builder = new StringBuilder();

        for (Map.Entry<String, String> entry : receipts.entrySet()) {
            String response = entry.getValue();
            response = response.replace("\\", "\\\\");
            response = response.replace("\n", "\\n");
            response = response.replace("\t", "\\t");

            builder.append(entry.getKey());
            builder.append("\t");
            builder.append(response);
            builder.append("\n");
        }

        writeFileSafely(receiptFile, builder.toString());
    }

    private void loadReceipts() throws IOException {
        receipts.clear();

        if (!Files.exists(receiptFile)) {
            return;
        }

        List<String> lines = Files.readAllLines(receiptFile, StandardCharsets.UTF_8);

        for (String line : lines) {
            if (line.trim().isEmpty()) {
                continue;
            }

            int tabIndex = line.indexOf('\t');
            if (tabIndex < 0) {
                continue;
            }

            String requestId = line.substring(0, tabIndex);
            String response = line.substring(tabIndex + 1);

            response = response.replace("\\t", "\t");
            response = response.replace("\\n", "\n");
            response = response.replace("\\\\", "\\");

            receipts.put(requestId, response);
        }
    }

    private static void writeFileSafely(Path target, String content) throws IOException {
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");

        Files.writeString(temp, content, StandardCharsets.UTF_8);
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    public static String cleanMessage(String message) {
        if (message == null) {
            return "";
        }
        return message.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
    }
}