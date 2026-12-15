# 模块 B 服务端测试记录

> 测试环境：Windows + JDK 17 + IntelliJ IDEA  
> 服务端入口：`marinefish.ServerMain`  
> 默认端口：63042  
> 测试客户端：`src/test/java/marinefish/TestClient.java`、`AddTest.java`  
> 合同版本：v1.1

---

## 1. 测试结果汇总（TestClient 首次运行实际输出）

```
===== 开始模块 B 测试 =====

--- T1 LIST ---
OK

--- T2 ADD 第一次 ---
OK|F0001|1

--- T2 ADD 重复编号 ---
ERR|DUP_ID|编号已经存在: F0001

--- T5 同 requestId 重发 ---
OK|F0001|1

--- T3 UPDATE 正确版本 ---
OK|F0001|2

--- T4 UPDATE 旧版本 ---
ERR|VERSION|记录已被别人改过，请刷新。当前版本 2，提交版本 1

--- T11 UPDATE 负数版本 ---
ERR|BAD_ARGS|版本号不能是负数

--- LIST 验证结果 ---
OK
F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|90.0|||2

--- 异常 ADD 列数不足 ---
ERR|BAD_ARGS|ADD 应该有 10 段，实际 4

--- GET 不存在 ---
ERR|NOT_FOUND|记录不存在: F9999

--- DELETE 正确版本 ---
OK|F0001|DELETED

--- DELETE 已删除 ---
ERR|NOT_FOUND|记录不存在: F0001
===== 测试结束 =====
```

---

## 2. 用例对照表

| 编号 | 用例 | 预期 | 实际 | 结论 |
|---|---|---|---|---|
| T1 | LIST 空库 | `OK` | `OK` | 通过 |
| T2 | ADD 第一次 | `OK\|F0001\|1` | 同左 | 通过 |
| T2 | ADD 重复编号 | `ERR\|DUP_ID` | `ERR\|DUP_ID\|编号已经存在: F0001` | 通过 |
| T5 | 同 requestId 重发 | 返回原回执，不重复插入 | `OK\|F0001\|1` | 通过 |
| T3 | UPDATE 正确版本 | `OK\|F0001\|2` | 同左 | 通过 |
| T4 | UPDATE 旧版本 | `ERR\|VERSION` | `ERR\|VERSION\|...当前版本 2，提交版本 1` | 通过 |
| T11 | UPDATE 负数版本 | `ERR\|BAD_ARGS` | `ERR\|BAD_ARGS\|版本号不能是负数` | 通过 |
| — | LIST 验证 | 体长 90.0，版本 2 | `F0001\|大黄鱼\|...\|90.0\|\|\|2` | 通过 |
| — | ADD 列数不足 | `ERR\|BAD_ARGS` | `ERR\|BAD_ARGS\|ADD 应该有 10 段，实际 4` | 通过 |
| — | GET 不存在 | `ERR\|NOT_FOUND` | `ERR\|NOT_FOUND\|记录不存在: F9999` | 通过 |
| — | DELETE 正确版本 | `OK\|F0001\|DELETED` | 同左 | 通过 |
| — | DELETE 已删除 | `ERR\|NOT_FOUND` | `ERR\|NOT_FOUND\|记录不存在: F0001` | 通过 |

> 说明：后续重跑 TestClient 时，因 `fish-receipts.txt` 保存了相同 requestId 的回执，T2/T4 会直接命中幂等缓存返回旧回执 `OK|F0001|1` / `OK|F0001|2`，属预期行为，也再次验证了 T5 幂等生效。

---

## 3. T6 重启恢复测试

**目的**：验证资料和每条记录的 version 重启后能恢复。

**步骤**：
1. 启动 `ServerMain`，用 TestClient 执行 ADD + UPDATE，使 `F0001` 变为体长 95.0、version=2。
2. 关闭 `ServerMain`。
3. 重新启动 `ServerMain`。
4. 发送 `LIST`。

**实际输出**：

```
--- T1 LIST ---
OK
F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|95.0|||2
```

**结论**：通过。重启后数据与 version=2 完整恢复。

---

## 4. T8 数据文件只读测试（Windows 手动）

**目的**：验证写盘失败时返回 `ERR|IO`，原数据不被破坏。

**步骤**：
1. 启动服务端，确认 `server-data/fish-data.txt` 已生成。
2. 右键 `fish-data.txt` → 属性 → 勾选“只读” → 确定。
3. 运行 `AddTest`，用带时间戳的新 requestId 发一次 ADD。
4. 观察返回，再发 `LIST` 确认原数据不变。
5. 取消只读。

**实际输出**：

```
ERR|IO|保存失败: server-data\fish-data.txt
```

再次 LIST：

```
OK
F0001|大黄鱼|Larimichthys crocea|石首鱼科|近岸|95.0|||2
```

**结论**：通过。写盘失败返回 `ERR|IO`，原数据未变，未多出 F0002。

---

## 5. T7 双客户端并发修改（待与 A 联调）

**目的**：两个客户端同时修改同一条记录，验证乐观锁。

**步骤**：
1. 客户端 A、B 都 `LIST` 拿到 `F0001` 的同一版本 v。
2. A 用 v 提交 UPDATE → 成功，版本变为 v+1。
3. B 仍用 v 提交 UPDATE → 应返回 `ERR|VERSION`。
4. B 刷新后拿到 v+1 再提交 → 成功。

**结论**：待联调后补。

---

## 6. T10 聊天长连接测试（待与 A 联调）

**目的**：验证 `CHAT` 提交后，其他客户端的长连接收到 `CHAT_PUSH` 推送。

**步骤**：
1. 启动服务端。
2. 客户端 A 建立长连接并发送 `PUSH|OPEN`，循环读推送。
3. 客户端 B 发送 `CHAT|组员B|测试消息`。
4. 客户端 A 应收到 `CHAT_PUSH|组员B|测试消息`。

**结论**：待联调后补。

---

## 7. T9 说明（属模块 A）

错误文件（列数不对）打开失败不破坏原数据，由模块 A 的 `FishFileIO` / `FishDocument` 负责，不在本记录范围。

---

## 8. 测试结论

- 模块 B 核心逻辑（增删改查、版本控制、幂等、错误处理）测试通过。
- 数据落盘与内存状态一致，写盘失败可回滚，错误路径返回约定错误码。
- T7、T10 待与模块 A 联调后补充记录。