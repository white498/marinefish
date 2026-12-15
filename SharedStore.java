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

public class SharedStore {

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

    private final Map<String, String> receipts = new HashMap<>();
    private final Map<String, Record> records = new LinkedHashMap<>();
    private final Path dataFile;
    private final Path receiptFile;
    private final Object lock = new Object();

    public SharedStore(Path dataFile, Path receiptFile) throws IOException {
        this.dataFile = dataFile;
        this.receiptFile = receiptFile;
        loadData();
        loadReceipts();
        System.out.println("[Store] 加载完成: 记录=" + records.size()
                + "，回执=" + receipts.size());
    }

    public List<Record> listAll() {
        synchronized (lock) {
            return new ArrayList<>(records.values());
        }
    }

    public Record get(String id) {
        synchronized (lock) {
            return records.get(id);
        }
    }

    public String mutate(String requestId, Mutation mutation) {
        synchronized (lock) {
            if (receipts.containsKey(requestId)) {
                return receipts.get(requestId);
            }

            String response;
            try {
                response = mutation.apply(this);
            } catch (BusinessException e) {
                return "ERR|" + e.getCode() + "|" + cleanMessage(e.getMessage());
            }

            // 主数据先落盘
            try {
                saveAll();
            } catch (IOException e) {
                try { loadData(); } catch (IOException ignore) {}
                return "ERR|IO|" + cleanMessage("保存失败: " + e.getMessage());
            }

            // 回执失败不影响本次成功
            try {
                receipts.put(requestId, response);
                saveReceipts();
            } catch (IOException e) {
                System.out.println("[Store] 回执保存失败（不影响主数据）: " + e.getMessage());
            }

            return response;
        }
    }

    public interface Mutation {
        String apply(SharedStore store) throws BusinessException;
    }

    public static class BusinessException extends Exception {
        private final String code;

        public BusinessException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String getCode() { return code; }
    }

    public String doAdd(String[] columns) throws BusinessException {
        Fish fish;
        try { fish = Fish.fromColumns(columns); }
        catch (Exception e) { throw new BusinessException("BAD_DATA", e.getMessage()); }

        if (records.containsKey(fish.getId())) {
            throw new BusinessException("DUP_ID", "编号已经存在: " + fish.getId());
        }

        records.put(fish.getId(), new Record(fish, 1));
        return "OK|" + fish.getId() + "|1";
    }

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
        try { fish = Fish.fromColumns(columns); }
        catch (Exception e) { throw new BusinessException("BAD_DATA", e.getMessage()); }

        int newVersion = current.getVersion() + 1;
        records.put(id, new Record(fish, newVersion));
        return "OK|" + id + "|" + newVersion;
    }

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

    private void saveAll() throws IOException {
        StringBuilder builder = new StringBuilder();
        builder.append("#id|nameCn|latin|family|habitat|maxLengthCm|note|source|version\n");
        for (Record record : records.values()) {
            builder.append(record.getFish().toColumns())
                    .append("|")
                    .append(record.getVersion())
                    .append("\n");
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
            if (line.trim().isEmpty() || line.startsWith("#")) continue;

            String[] fields = line.split("\\|", -1);
            if (fields.length != 9) {
                throw new IOException("第 " + lineNumber + " 行应该是 9 列");
            }

            try {
                String[] fishColumns = new String[8];
                for (int i = 0; i < 8; i++) fishColumns[i] = fields[i];

                Fish fish = Fish.fromColumns(fishColumns);
                int version = Integer.parseInt(fields[8]);
                if (version < 1) throw new IOException("版本号必须大于 0");

                records.put(fish.getId(), new Record(fish, version));
            } catch (Exception e) {
                throw new IOException("第 " + lineNumber + " 行数据有问题: " + e.getMessage());
            }
        }
    }

    private void saveReceipts() throws IOException {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : receipts.entrySet()) {
            String response = entry.getValue()
                    .replace("\\", "\\\\")
                    .replace("\n", "\\n")
                    .replace("\t", "\\t");
            builder.append(entry.getKey()).append("\t").append(response).append("\n");
        }
        writeFileSafely(receiptFile, builder.toString());
    }

    private void loadReceipts() throws IOException {
        receipts.clear();
        if (!Files.exists(receiptFile)) {
            return;
        }

        for (String line : Files.readAllLines(receiptFile, StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty()) continue;
            int tabIndex = line.indexOf('\t');
            if (tabIndex < 0) continue;

            String requestId = line.substring(0, tabIndex);
            String response = line.substring(tabIndex + 1)
                    .replace("\\t", "\t")
                    .replace("\\n", "\n")
                    .replace("\\\\", "\\");
            receipts.put(requestId, response);
        }
    }

    private static void writeFileSafely(Path target, String content) throws IOException {
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temp, content, StandardCharsets.UTF_8);
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    public static String cleanMessage(String message) {
        if (message == null) return "";
        return message.replace('|', '/').replace('\n', ' ').replace('\r', ' ');
    }
}