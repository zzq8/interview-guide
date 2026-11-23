# 01 · 结构化知识库召回实验

本目录提供真实 DashScope 模型的对照实验、100 行工作簿的消费短测，以及任务 07、08 所需的固定数据。所有问答都是为实验编写的合成中文面试材料。开发集、保留集和数据清单在版本库里可独立审阅。

## 运行准备

执行候选版本的人工发布验收时，从 [09 人工验收运行说明](09.md) 开始。该页串起双会话联验、召回盲测、07／08 性能报告、旧入口回归和回退恢复，并提供结果填写表。

在项目根目录执行以下命令。使用 Python 3.10+，需要 `openpyxl`、`numpy`，PostgreSQL 短测另需 `psycopg[binary]`。在已有 Python 环境中安装缺失的依赖即可。模型认证通过环境变量 `AI_BAILIAN_API_KEY` 或项目现有的本地 `.env` 读取，示例和报告均不含凭据。

```sh
python3 -m venv build/recordkb-env
. build/recordkb-env/bin/activate
python -m pip install numpy openpyxl 'psycopg[binary]'
python scripts/recordkb-pilot/fixtures.py build/recordkb-pilot
```

## 四组开发集对照

`data/records.jsonl` 提供 12 个稳定记录键，包含零问法、多个问法和易混淆答案。生成的 `semantic.xlsx` 按同一顺序保留正文与问法。开发集 24 题（18 道有答案、6 道库外），独立保留集 16 题（12 道有答案、4 道库外）。其中有一道开发题同时关联两条记录。每道题标记所属组别，输入检查覆盖键的唯一性、标注有效性，以及开发／保留问题与已录入问法之间的文本重复。

从以下命令获得可供 04 使用的两路阈值。一次运行只对选定集合的问题、索引问法和记录正文进行真实编码。开发阶段为保留集校验重复和计算文件指纹。保留集的问题不参与阈值选择。

```sh
python scripts/recordkb-pilot/recall.py dev build/recordkb-pilot/frozen.json build/recordkb-pilot/dev-report.json
```

- 使用北京 DashScope `text-embedding-v3`、1024 维、余弦相似度，模板版本 `record-kb-v1`。QA 为“标题：”加标题、换行、“正文：”加正文；QQ 为单条原样问法。每个输入上限 8,192 token，每次最多 10 个输入。固定样本的长度远低于上限。北京地域官方限额为每分钟 1,800 个请求、1,200,000 输入 token。运行时应另外注明账号共享使用情况和可用配额。 [模型接口](https://help.aliyun.com/zh/model-studio/embedding-interfaces-compatible-with-openai) · [限流说明](https://help.aliyun.com/zh/model-studio/rate-limit)
- A 用正文，B 用标题和正文，C 用问法，D 同时用 B、C。在开发集以 0.02 为步长扫描 [0,1]，A、B、C 分别最大化 Hit@1 减库外误召率；同分依次选 Recall@5、MRR 较高者，再取较高阈值。D 采用 B 的 QA 和 C 的 QQ 阈值，两路分别过滤、按稳定记录键聚合最高分。得分相等时按键升序。
- `frozen.json` 保存正文对照阈值、QA 阈值、QQ 阈值、模型／模板和三个输入文件的 SHA-256。已存在的冻结文件会被保护。复现实验时请指定另一份输出路径。向 04 交付 `thresholds.qa` 和 `thresholds.qq`。
- `dev-report.json` 为每一组输出样本数、Hit@1、Recall@5、MRR、库外误召率的分子和分母，并列出每道问题前五条记录键和得分，可按键在语料中取回正文。Recall@5 逐题计算相关记录命中比例；MRR 按阈值过滤后的完整排名计算。文件还列出代表性坏例和 A→B、B→D 首位得失。可按 `group=口语` 对净增首位做复核。

任务 09 在冻结后使用下列命令做一次保留集终评。输入指纹或配置发生变化会中止执行。

```sh
python scripts/recordkb-pilot/recall.py holdout build/recordkb-pilot/frozen.json build/recordkb-pilot/holdout-report.json
```

## 100 行真实编码与提交短测

优先使用已安装 pgvector 的独立测试 PostgreSQL，向当前进程提供 `PILOT_PG_DSN` 连接环境变量。实验创建一张名称随机的专用向量表，正常退出及 Python 异常退出时清理；测试账号需有建表权限。每行一次实际请求，1 个 QA 和 3 个 QQ 在同一个数据库事务提交。报告记录数据库、扩展版本、实际编码和提交耗时。单机也可用独立临时 SQLite 文件演练数据与流程；SQLite 结果仅用于本机分析。

```sh
python scripts/recordkb-pilot/import_pilot.py build/recordkb-pilot/p3-100.xlsx build/recordkb-pilot/import-100-pg.json --store postgres --consumers 1
# 本地 SQLite 演练同样会调用真实模型
python scripts/recordkb-pilot/import_pilot.py build/recordkb-pilot/p3-100.xlsx build/recordkb-pilot/import-100-local.json --store sqlite --consumers 1
```

开始时钟取自读取 XLSX 前；整表读取、校验后统一入实验队列。逐行记录入队到消费者拿到工作、请求编码（含重试等待）、序列化与数据库提交、启动到该行提交完成的时间。终点是 100 行消费完毕且核对持久化的 100 QA 和 300 QQ 后。数据库连接准备、建表和清理在计时外。报告提供逐行样本、均值、P95、最大等待、首行提交、总耗时、每分钟行数／片段数／输入 token 数、输入 token 总数、自动重试数、实际 HTTP 429 次数和供应商返回的限流头（若有）。限流、暂时性服务错误和连接超时允许首次以外最多三次重试。失败轮次保留终端失败原因，不能据此计算成功吞吐。

用目标 1,000 行／900 秒折算至少 66.7 行／分钟，100 行／120 秒对应 50 行／分钟。以单消费者实测每行平均编码加提交秒数 `t` 初估 `ceil(1000*t/900)` 名消费者，至少一名；再用 `--consumers N` 实测候选并发、重试与排队，选满足吞吐且保留上传、检索核验时间的最小值。需求中的 30 秒首条计时终点为正式接口返回正确正文及 QQ 命中；本短测所记的首次提交是过程指标。07、08 使用 Spring AI、Redis 和正式接口验证发布门槛。

## 07、08 固定数据

生成器按演练单编号创建 10,000 条稳定记录，每条含三条各不相同的问法、独特标题和 100–300 字的场景答案。`manifest.jsonl` 按键记录完整内容，适合将独特标题映射到导入后分配的记录 ID。工作簿均为单页三列表头，问法在单元格内用实际换行分隔。

| 用途 | 准备与运行顺序 |
| --- | --- |
| P1 满量库 | 在空库依次导入 `p1-01.xlsx` 至 `p1-10.xlsx`，每份 1,000 行。核对 10,000 条 READY、10,000 QA、30,000 QQ。 |
| P2 检索计时 | 在上述库用 `p2.jsonl` 的 200 道不同中文问题（170 道有对应记录，30 道库外）。正式检索接口就绪后运行下面的驱动。 |
| P3 新增 100 行 | 在单独空库导入 `p1-01.xlsx` 至 `p1-09.xlsx` 及 `prefill-9001-9900.xlsx`。待 9,900 条就绪、队列清空，计时上传 `p3-100.xlsx`（第 9,901–10,000 条）。 |
| P3 新增 1,000 行 | 在另一个空库仅导入 `p1-01.xlsx` 至 `p1-09.xlsx`。待 9,000 条就绪、队列清空，计时上传 `p3-1000.xlsx`（第 9,001–10,000 条）。 |

```sh
python scripts/recordkb-pilot/latency.py http://localhost:8080 "$KB_ID" build/recordkb-pilot/p2.jsonl build/recordkb-pilot/p2-report.json
```

P2 驱动五个客户端闭环并发，预热 20 次后正式发送 200 题。时钟从发出请求到读取完整响应体，每个错误及耗时落盘；200 个业务响应都正常才计算升序第 190 个耗时，门槛为 2 秒。07 另从应用侧对应时间窗口获取模型和 SQL 分段耗时。P3 两档分别执行，每两秒检查当前批次状态，用清单中的问法、正文、对应记录 ID 确认首次真实命中和最终抽查，计时到最后一次核验完成。完整口径见[根需求第 7 节](../../RAG结构化知识库调研.md)。

## 验收记录（执行时填写）

| 记录项 | 结果来源及待填内容 |
| --- | --- |
| 环境 | 日期、主机 CPU／内存／磁盘、网络位置、实际 PG／pgvector 版本、模型区域、配额及同期调用 |
| 开发集 | A/B/C/D 各项分子、分母，A→B、B→D 首位得失、代表性误召与漏召，冻结文件路径 |
| 双路阈值 | QA、QQ、模型、维度、模板版本和语料指纹 |
| 100 行短测 | 数据库类型、消费者数、首行提交时间、总耗时、排队／编码／提交各自均值和 P95、行／分钟、token／分钟、限流／重试 |
| 消费者决策 | 目标吞吐、按单消费者实测得到的并发候选、复测结果及选择依据 |

目前只记录过一次模型连接探针，单条合成问题返回了 1024 维、9 个输入 token。四组对照、冻结阈值、100 行提交吞吐及 P1–P3 均待正式执行。

## 07、08 正式接口验收

先用上文的 `fixtures.py` 在同一目录生成一套固定数据，再填好 01 的冻结阈值，确认后端实际使用同一组值。使用连接到专用测试 PostgreSQL、Redis 和真实模型的应用。准备底库也会产生模型调用。以下四项按顺序错峰运行，尤其要等上一个库完成索引后再测下一个库。

| 顺序 | 入口 | 产出 |
| --- | --- | --- |
| 1 | [08 两行导入和并发删除联验](smoke.md) | 先排查功能问题，保留真实导入、搜索和删除证据 |
| 2 | [07 满量库和 P95](07.md) | P1 核验、一轮 P2 的 200 次原始结果、端到端 P95 与分段观测 |
| 3 | [08 计时：100 行](08.md) | 在 9,900 条 READY 的独立库上传，记录首次与整批可搜耗时 |
| 4 | [08 计时：1,000 行](08.md) | 在另一份 9,000 条 READY 底库重复同一口径 |

在已安装 01 依赖的环境另装 `redis`。设置 `PILOT_PG_DSN` 指向后端实际使用的测试数据库，`PILOT_REDIS_URL` 指向应用使用的 Redis 实例和逻辑库。验收 SQL 默认使用只读连接；并发删除联验所需的锁权限见其说明。只通过正式应用接口创建、导入与删除业务记录。

### 环境记录

将以下内容另存为本轮的 `env.json`。将空字符串与 null 换为实测环境值，阈值填实际部署数值；供应商未披露的配额可保留 null，并在观测说明中注明。消费者数是同时运行的结构化索引消费者总数。请勿把连接密码或 API Key 填入报告。

```json
{
  "vcpus": null,
  "memory_gib": null,
  "storage": "",
  "network": "",
  "provider": "dashscope",
  "model": "text-embedding-v3",
  "region": "",
  "qa_threshold": null,
  "qq_threshold": null,
  "consumers": null,
  "quota_rpm": null,
  "quota_tpm": null,
  "rate_limit_observation": "",
  "revision": ""
}
```

### 准备独立底库

从项目根目录运行。每次调用都新建一个库并输出 `kb_id`，上传过程及最终状态写入指定的新报告。底库准备时间不计入 P2 或 P3。每一轮单独准备，保留底库供排查。若使用已有专用库，可直接使用各驱动的前置核验。

```sh
BASE=http://localhost:8080
python scripts/recordkb-pilot/prepare.py "$BASE" p1 build/recordkb-pilot build/p1-seed.json
# 测完 07 再准备下轮
python scripts/recordkb-pilot/prepare.py "$BASE" p3-100 build/recordkb-pilot build/p3-100-seed.json
# 测完 100 行再准备下轮
python scripts/recordkb-pilot/prepare.py "$BASE" p3-1000 build/recordkb-pilot build/p3-1000-seed.json
```

P2 和 P3 的 JSON 报告在实际运行后生成。重复 P3 时使用首次导入条件仍成立的新库，保留失败报告。
