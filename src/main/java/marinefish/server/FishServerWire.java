package marinefish.server;

/**
 * 协议处理：把请求字符串翻译成 SharedStore 的方法调用。
 */
public class FishServerWire {

    private final SharedStore store;
    private final PushHub pushHub;

    public FishServerWire(SharedStore store, PushHub pushHub) {
        this.store = store;
        this.pushHub = pushHub;
    }

    public String handle(String request) {
        try {
            String[] parts = request.split("\\|", -1);
            String command = parts[0];

            if (command.equals("LIST")) {
                return handleList();
            }
            if (command.equals("GET")) {
                return handleGet(parts);
            }
            if (command.equals("ADD")) {
                return handleAdd(parts);
            }
            if (command.equals("UPDATE")) {
                return handleUpdate(parts);
            }
            if (command.equals("DELETE")) {
                return handleDelete(parts);
            }
            if (command.equals("CHAT")) {
                return handleChat(parts);
            }

            return "ERR|BAD_CMD|未知命令: " + SharedStore.cleanMessage(command);

        } catch (Exception e) {
            return "ERR|INTERNAL|" + SharedStore.cleanMessage(e.getMessage());
        }
    }

    private String handleList() {
        StringBuilder builder = new StringBuilder("OK");

        for (SharedStore.Record record : store.listAll()) {
            builder.append("\n");
            builder.append(record.getFish().toColumns());
            builder.append("|");
            builder.append(record.getVersion());
        }

        return builder.toString();
    }

    private String handleGet(String[] parts) {
        if (parts.length < 2) {
            return "ERR|BAD_ARGS|GET 需要 id";
        }

        SharedStore.Record record = store.get(parts[1]);
        if (record == null) {
            return "ERR|NOT_FOUND|记录不存在: " + SharedStore.cleanMessage(parts[1]);
        }

        return "OK|" + record.getFish().toColumns() + "|" + record.getVersion();
    }

    private String handleAdd(String[] parts) {
        if (parts.length != 10) {
            return "ERR|BAD_ARGS|ADD 应该有 10 段，实际 " + parts.length;
        }

        String requestId = parts[1];
        final String[] columns = new String[8];

        for (int i = 0; i < 8; i++) {
            columns[i] = parts[i + 2];
        }

        return store.mutate(requestId, new SharedStore.Mutation() {
            @Override
            public String apply(SharedStore s) throws SharedStore.BusinessException {
                return s.doAdd(columns);
            }
        });
    }

    private String handleUpdate(String[] parts) {
        if (parts.length != 12) {
            return "ERR|BAD_ARGS|UPDATE 应该有 12 段，实际 " + parts.length;
        }

        String requestId = parts[1];
        final String locateId = parts[2];

        final int version;
        try {
            version = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            return "ERR|BAD_ARGS|version 不是整数";
        }

        final String[] columns = new String[8];
        for (int i = 0; i < 8; i++) {
            columns[i] = parts[i + 4];
        }

        if (!locateId.equals(columns[0])) {
            return "ERR|BAD_ARGS|id 不一致";
        }

        return store.mutate(requestId, new SharedStore.Mutation() {
            @Override
            public String apply(SharedStore s) throws SharedStore.BusinessException {
                return s.doUpdate(locateId, version, columns);
            }
        });
    }

    private String handleDelete(String[] parts) {
        if (parts.length != 4) {
            return "ERR|BAD_ARGS|DELETE 应该有 4 段，实际 " + parts.length;
        }

        String requestId = parts[1];
        final String id = parts[2];

        final int version;
        try {
            version = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            return "ERR|BAD_ARGS|version 不是整数";
        }

        return store.mutate(requestId, new SharedStore.Mutation() {
            @Override
            public String apply(SharedStore s) throws SharedStore.BusinessException {
                return s.doDelete(id, version);
            }
        });
    }

    private String handleChat(String[] parts) {
        if (parts.length != 3) {
            return "ERR|BAD_ARGS|CHAT 应该有 3 段";
        }

        String nickname = parts[1];
        String content = parts[2];

        if (content.contains("\n") || content.contains("\r")) {
            return "ERR|BAD_ARGS|聊天内容不能有换行";
        }

        pushHub.broadcast("CHAT_PUSH|" + nickname + "|" + content);
        return "OK|" + nickname + "|" + content;
    }
}