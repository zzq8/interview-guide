# 结构化知识库 V1 需求与实施计划

2026-11-23 · V1 开发与验收基线 · 适用项目 `interview-guide`

[查看 V1 业务活动图与端到端时序图](结构化知识库V1流程图.md)

## 1. 目标、范围与可行性

**可以在当前项目实现。** 在现有 `app` 内新增 `modules/recordkb/` 业务模块，在 React 前端增加“结构化知识库”入口。用户建一个空库就能录入第一条知识，也能把一张 Excel 一次导入该库。随后在库内提问，通过标题和正文（QA）或自定义问法（QQ）找到同一条权威答案，并看到命中依据。

| 首版需求 | 用户可以完成的事 | 验收依据 |
| --- | --- | --- |
| 知识库 CRUD | 建库、查看库列表与详情、修改名称和说明、删除库。一个库独立管理自己的记录。 | A1、A6 |
| 库内记录与多问法 | 每个库都能手工新增多条记录，查看、编辑或删除任一条。手工和导入的记录都能编辑 `title`、`content`、`features`。每条记录的问法列表可连续添多条、逐条修改、逐条删除或清空。 | A1、A2、A6 |
| Excel 导入 | 在目标库下载样表、上传、看到新增数量或错误位置。修正文件后可重试。 | A3、A4 |
| 建索引与恢复 | 保存后立即能管理记录，索引就绪后可检索。页面显示进度、失败原因及重试入口。 | A5、A6、A7 |
| 单库 QQ/QA 召回 | 输入一个问题，返回本库按相关度排列的不同记录。用户能看到正文、命中通道、最佳问法和分数，也能区分无结果与查询失败。 | A4、A6、A8 |

**首版使用一个共享工作区，不做账号隔离。** 工作区内的使用者都能查看、创建、编辑、删除各库及其记录。列表、写入、导入和检索都以知识库 ID 确定操作范围。两个库可以收录相似内容，每次检索只返回所选库的记录。

首版交付独立管理页、单工作表 `.xlsx` 导入和单库精确检索。字段与接口见第 2–6 节，功能用例和容量、响应时间、导入时效的发布门槛见第 7 节。第 8 节给出实施顺序与真实模型评测方法。已有文件知识库、面试题库和聊天选库继续使用原入口。聊天接入、自动生成问法、跨库检索和独立标题索引留待后续。附录保留两个社区论坛、GitHub 和当前项目的调研依据。

## 2. 一条记录如何录入、编辑和被找到

一个知识库有零到多条记录（Record）。每条记录只属于一个库，表达一个能独立作答的知识片段（chunk）。从库列表创建空库，进入详情后可选“新增记录”或“导入 Excel”。详情显示记录列表、各索引状态数量和检索输入框。新建与编辑使用同一张表单，保存时防止重复点击。成功后显示索引状态，刷新可看到最新进度。校验失败保留输入，版本冲突保留本次草稿并提示重新读取最新记录。

| 字段 | 保存与校验规则 |
| --- | --- |
| 库名称与说明 | `name` 为非空文本，去首尾空白。`description` 可空，空白保存为 `null`。以 `kbId` 标识库，允许同名。改名不触发索引任务。 |
| `title` | 必填，去首尾空白后有内容。标题与正文一起进入 QA。 |
| `content` | 必填，去首尾空白，保留段内空格和换行，换行统一为 LF。它是检索结果展示的权威答案。同一库允许多条记录标题相同，按 `recordId` 区分。 |
| `features` | 有序字符串列表（Java `List<String>`，JSON 字符串数组）。一项是一条能由正文回答的问法。表单每行一个输入框，可新增或移除任意行。保存时逐项去首尾空白、去空项，按文本精确去重并保留首次顺序。零项保存为 `[]`。单项里出现换行或非字符串值，给出字段错误。 |
| 输入边界 | 首版默认每条最多 10 个**清洗后**的问法，手工和导入共用。用库对应模型的单条输入预算分别校验整段 QA 和每条 QQ，检索时同样校验问题。超出预算提示具体字段，长正文由录入者拆成多条，保留完整答案。 |

新增和编辑都必须传三个字段。新增记录版本从 1 开始。编辑按 `version` 整体提交三个字段及完整问法数组。缺少数组或传 `null` 属于参数错误，传 `[]` 表示清空。先校验版本，已过期则拒绝本次写入。版本一致且清洗后三个字段与当前值相同，返回当前记录。有实际修改时内容版本加一，变更与索引可见时间见第 4 节。

### 一条线程池知识如何生成三个向量

以下用一条 Java 面试知识说明三列各自的作用。手工表单录入同一条时，应产生相同的模型输入。拒绝策略的触发条件见官方说明。[Java 25 文档](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.CallerRunsPolicy.html)

| title | content | features（同一单元格内每行一个问法） |
| --- | --- | --- |
| Java 线程池的 CallerRunsPolicy | 线程池无法接收任务且尚未关闭时，由提交任务的线程执行该任务。线程池已关闭时，任务会被丢弃。 | 线程池满了，谁来执行任务？<br>CallerRunsPolicy 在池关闭后还执行吗？ |

假设该记录 ID 为 42，系统生成 **3 个向量**。

| 通道 | 送入 Embedding 模型的文本 | 命中后如何使用 |
| --- | --- | --- |
| QA（问题对答案） | `标题：Java 线程池的 CallerRunsPolicy\n正文：线程池无法接收任务且尚未关闭时……`，实际输入为完整标题和正文 | 给短正文补足主题，支持用答案中的事实找到记录 42 |
| QQ（问题对问题） | `线程池满了，谁来执行任务？` | 记录 42，第 1 种问法 |
| QQ（问题对问题） | `CallerRunsPolicy 在池关闭后还执行吗？` | 记录 42，第 2 种问法 |

用户问“线程池都关了，这个拒绝策略还会执行任务吗？”时，可能同时命中第 2 种问法和正文。最终只展示记录 42 一次，并从 `content` 取出“线程池已关闭时，任务会被丢弃”这一依据。即便只命中 QQ，也要读正文。录入 features 时应逐项检查正文能否回答该问法。“Java”“并发”一类分类标签可以覆盖很多条目，用作 QQ 容易召回过宽。

**标题先并入 QA。** 这样能补回正文省略的对象，每条记录只需一个 QA 向量。独立标题向量能给极短查询增加一个入口，但会增加一个候选，也可能放大“使用说明”等泛标题。DPR 实现提供把标题与段落共同编码的先例。FAQ 检索论文则分别训练了问题匹配模型和答案匹配模型。两者支持实验设计，项目上的效果由第 8 节的对照实验验证。[DPR 段落编码实现](https://github.com/facebookresearch/DPR/blob/main/generate_dense_embeddings.py) · [Mass 等，ACL 2020](https://aclanthology.org/2020.acl-main.74/)

## 3. Excel 导入与回执

首版样表为单张工作表的 `.xlsx`，作为前端静态文件在库详情提供下载。文件只作为新增记录的输入。每次上传的目标库由当前页面和接口路径确定。样表沿用第 2 节的线程池示例，演示如何在同一个问法单元格内另起一行。

| 步骤 | 必须满足的行为 |
| --- | --- |
| 读表 | 第一行是 `title`、`content`、`features` 三个表头，去首尾空白后按列名精确匹配，允许换序。缺列、重名、有额外数据列、多工作表、损坏的工作簿均报错。每个非空数据行产生一条记录。跳过全空行，仅表头或全为空行则提示“没有可导入记录”。 |
| 转字段 | 三列按文本读取，空的问法单元格转成 `[]`。问法先按单元格里的实际换行拆分（兼容 CRLF、LF、CR），再走第 2 节的统一校验。逗号属于问法内容。正文中的换行原样分段。公式、数字、日期等非文本值返回单元格错误，纯数字文本可作为文本导入。 |
| 校验与提交 | 首版默认每文件最多 5 MiB、1,000 个非空数据行，表头不计入。先验证文件、解析整表、收集字段错误，再在一个短事务内写回执和全部记录。任一行失败，本次新增 0 条、无索引任务。文件级错误给原因，行级错误标 Excel 原始行号（表头为第 1 行）及列名。 |
| 去重与检索进度 | 以 `(kbId, 文件原始字节的 SHA-256)` 识别成功导入。同库重传包括并发上传，只提交一批，返回原批次 ID 和首次行数，本次新增 0 条。不同库可各导一次。字节变化的文件按整表追加，不按标题更新。手工编辑或删除已导记录后，重传原文件也不会覆盖或恢复它。 |
| 结果展示 | 事务提交即显示“已导入 N 条”。记录从 `PENDING` 开始，用户在库详情查看可检索数和失败条目，失败可逐条重试。索引失败不会撤销已导入的其他记录。批次回执统计历史导入数量，库详情统计当前记录。 |

沿用 `FileValidationService` 的空文件／大小检查和 `FileHashService` 的 SHA-256，新增 Apache POI XSSF 按单元格类型和原始行号读取。显式声明与现有依赖树兼容的 `poi-ooxml`。新入口接受能按 XLSX 打开的 `.xlsx` 文件，原文件知识库按既有白名单处理上传。[文件校验](app/src/main/java/interview/guide/infrastructure/file/FileValidationService.java) · [文件哈希](app/src/main/java/interview/guide/infrastructure/file/FileHashService.java) · [POI 表格读取说明](https://poi.apache.org/components/spreadsheet/quick-guide.html)

## 4. 数据保存、索引状态和删除

PostgreSQL 业务表保存标题、正文和问法，同库 pgvector 表保存可重建的索引。一条记录有 N 个有效问法，就有 1 个 QA 和 N 个 QQ。QA 输入固定为 `标题：{title}\n正文：{content}`（中间为实际换行），QQ 输入为对应的完整问法。标题或正文一改，QA 向量就要更新。首版在记录任何字段实际变化时整体重建，清空问法后只保留 QA。

| 新表 | 字段与约束 |
| --- | --- |
| `record_kb` | 库 ID、名称、说明、创建和更新时间，建库时绑定的索引配置标识（供应商 ID、模型标识、维度、输入模板版本，必要时含服务部署标识）。建库读取当前有效配置，需具备 1024 维的可用配置才能建库，此步骤无需调用远端模型。 |
| `record_kb_record` | 记录 ID、库外键、三个内容字段（有序 `features JSONB`）、内容版本、索引状态、本次处理标识、重试次数、最近进展时间、失败原因、创建和更新时间。按库 ID 建索引。异步状态更新只改任务字段。 |
| `record_kb_segment` | 记录外键、内容版本、`kind`、`ordinal`、`embedding vector(1024)`。唯一键为（记录 ID、版本、kind、ordinal）。QA 的序号固定为 0，QQ 从 1 开始，与该版本问法顺序对应。命中时按记录 ID 和版本回表读正文。 |
| `record_kb_import` | 导入 ID、库外键、文件 SHA-256、成功导入行数、导入时间。同库文件哈希唯一。只有成功提交的文件占用去重键。 |

### 索引状态与用户操作

| 状态 | 进入与离开条件 | 页面与检索行为 |
| --- | --- | --- |
| `PENDING` 待处理 | 新增、有效编辑、手工重试或自动重试后进入。消费者按当前版本领取后转 `PROCESSING`。 | 可查看、编辑、删除，暂不参与检索。 |
| `PROCESSING` 处理中 | 领取时生成本次处理标识。全批完成转 `READY`。暂时失败进入有限重试，超时由恢复任务接管。 | 与待处理相同。编辑产生新版本，旧任务失去写入资格。 |
| `READY` 可检索 | 完整索引与状态在同一事务提交。实际编辑后回到 `PENDING`。 | 当前版本参与检索。只改库名称和说明时继续可检索。 |
| `FAILED` 失败 | 永久错误或当前轮重试耗尽。保留最近一次可展示的原因。 | 管理页可读、可改、可删除，检索跳过。修正内容会建新版本，修复服务后可重试同一版本。 |

1. **保存与投递。** 短事务保存记录及 `PENDING`，提交后发送 `recordId + version`。以业务表为恢复依据，定期补投滞留任务、回收超时处理。版本、本次处理标识及重试计数在成功、失败、超时三个写入路径都作条件判断。沿用 Redis Stream 模板，首次尝试之外自动重试最多 3 次。补投也受同一轮预算约束。手工重试对失败的当前版本开启新一轮。现有消费模板的终态消息只写重试次数。新消费者要在报错时按本次处理标识保存可展示的具体原因（如供应商超时、向量维度不符），让用户能判断该重试还是改配置。[消费模板](app/src/main/java/interview/guide/common/async/AbstractStreamConsumer.java)
2. **模型与分批。** 建库时解析并保存实际模型标识，消费者与查询均用指定的 `providerId` 获取模型，并核对库的配置。现有注册表的默认供应商解析和配置快照是私有方法。实施时共用同一次配置解析来取得标识与模型实例，避免分别读取时遇到配置切换。全局默认供应商改变后，已有库继续使用原绑定。原模型不可用或配置不匹配时给出配置错误，保留业务记录。恢复原配置后重试。主动切换已有库的模型涉及全库重建，另行实施。当前通用 `EmbeddingModel` Bean 会动态取默认模型，不能直接用于已绑定的库。[模型注册表](app/src/main/java/interview/guide/common/ai/LlmProviderRegistry.java) · [默认模型委托](app/src/main/java/interview/guide/common/config/LlmEmbeddingConfig.java)
3. **原子发布。** 在事务外按供应商批次上限编码，检查每批的数量、维度与输入顺序，拒绝无效余弦向量（非有限值或零向量）。同一版本全部成功后，在短事务锁定记录，复核版本和本次处理标识，一次替换索引并置为 `READY`。默认 DashScope v3 每次最多 10 段，一条有 10 个问法的记录有 11 段，需分两批。第二批失败时 11 段均不可见。Spring AI 的默认向量存储会写入文档全文，此处直接使用 `EmbeddingModel` 批量编码，由专用 JDBC 仓储保存向量。[供应商接口限制](https://help.aliyun.com/zh/model-studio/embedding-interfaces-compatible-with-openai) · [项目现有分批实现](app/src/main/java/interview/guide/modules/knowledgebase/service/KnowledgeBaseVectorService.java) · [Spring AI 写入实现](https://raw.githubusercontent.com/spring-projects/spring-ai/v2.0.0/vector-stores/spring-ai-pgvector-store/src/main/java/org/springframework/ai/vectorstore/pgvector/PgVectorStore.java) · [Embedding 接口](https://raw.githubusercontent.com/spring-projects/spring-ai/v2.0.0/spring-ai-model/src/main/java/org/springframework/ai/embedding/EmbeddingModel.java)
4. **删除。** 删记录前确认标题，删库前确认库名及当前记录数。确认后在一个事务内删除。记录删除级联其向量，库删除级联记录、向量和导入回执。提交后的新请求不能再读到或搜到已删数据。处理中的任务若找不到对应记录、当前版本或处理标识，直接结束并确认消息。删除 A 库不影响 B 库。

## 5. 单库 QQ/QA 检索契约

1. 先校验目标库和 `question`。问题去首尾空白后必须非空。`topK` 默认 5，首版取值 1–20，统计单位是不同记录数。空库或全库没有 `READY` 记录时返回空数组。对有就绪数据的库，将原问题编码一次，核对返回向量维度正确、各分量为有限值且向量长度大于零。QA 和 QQ 共用这个向量。
2. 在目标库、`READY` 状态、片段版本等于记录当前版本的范围内精确计算余弦相似度 `score = 1 - (embedding <=> queryVector)`。QA、QQ 分别与各自阈值比较，等于阈值也算命中。两个阈值由第 8 节开发集实验给定，记录在与模型匹配的配置中。
3. **先按记录聚合，再取 Top K。** 同一记录保留合格的 QA 分和最高的合格 QQ 分。QQ 同分选序号较小的问法。最终分取两路合格分的最大值，按最终分降序、`recordId` 升序返回。按原始精度排序，界面可四舍五入。同一记录只占一位。
4. 用同一条 SQL 在当前库内完成排序并关联记录，读取对应版本的标题、正文和最佳问法。未过阈值的通道得分为 `null`。两路都未过阈值则排除该记录。有效库零命中返回成功和 `[]`。模型不匹配、服务或数据库故障返回业务错误，界面可提示如何重试。

例如固定阈值为 QA 0.80、QQ 0.85（仅排序测试），A 的两个问法得 0.99、0.98，B 的正文得 0.96。取前两条时得到 A、B。若 A 的正文也得 0.90，A 仍只出现一次，返回 `matchedRoutes=["QA","QQ"]`、`score=0.99`，最佳问法取 0.99 那条。只命中 QQ 时同样展示 A 的权威正文。

首版以精确结果作为基线。按第 7 节的单库验收规模，1 万条记录、平均 3 个问法共需 4 万个向量。1024 维的向量值约占 157 MiB，表行和数据库维护空间另计。用目标规模测量查询耗时的第 95 百分位（P95）。超出预算时再评估 HNSW 的分路候选、过滤后候选不足及相对精确检索的漏召。pgvector 0.8.0 起可评估迭代扫描。[pgvector 距离、存储与过滤说明](https://github.com/pgvector/pgvector#filtering)

## 6. 前后端接口与页面交付

统一前缀 `/api/record-kbs`，表内路径相对此前缀，“集合”即前缀本身。所有子资源先限定 `kbId`。库不存在、记录不存在及使用其他库的路径读写记录，均按资源不存在处理。同一工作区的不同会话看到相同的库和记录。接口按库与记录的归属处理，首版无需传账号 ID 或工作区 ID。

| 操作 | 方法与路径 | 输入与成功结果（`Result.data`） |
| --- | --- | --- |
| 建库、改库 | `POST 集合`、`PUT /{kbId}` | `{name, description}`，说明可省略或置空，PUT 整体保存。返回库详情。 |
| 查库、删库 | `GET 集合`、`GET /{kbId}`、`DELETE /{kbId}` | 集合返回分页库列表，详情返回一个库，删除成功返回 `null`。 |
| 建记录、改记录 | `POST /{kbId}/records`、`PUT /{kbId}/records/{recordId}` | 新增传 `{title, content, features}`，编辑还须传读取时的 `version`，返回保存后的记录。 |
| 查记录、删记录 | `GET /{kbId}/records`、`GET /{kbId}/records/{recordId}`、`DELETE /{kbId}/records/{recordId}` | 列表分页，详情包含可回填表单的全部字段。删除成功返回 `null`。 |
| 导入 | `POST /{kbId}/imports` | `multipart/form-data`，文件字段名为 `file`。返回下述导入回执。 |
| 重试索引 | `POST /{kbId}/records/{recordId}/retry` | 传 `{version}`。当前版本为 `FAILED` 才重新投递。同版本已排队、处理中或就绪时返回当前记录。旧版本按编辑冲突处理。 |
| 检索 | `POST /{kbId}/search` | `{question, topK?}`。返回按第 5 节排序的命中数组。 |

**管理接口。** 两个列表用 `page`（从 0 开始，默认 0）、`size`（默认 20，范围 1–100），按 ID 降序稳定分页，越过末页返回空列表，非法参数报错。分页结构为 `{items, page, size, total}`。库对象包含 `kbId, name, description, recordCount, statusCounts`，其中 `statusCounts` 的四个键为第 4 节状态，空库均为 0，其和为 `recordCount`。记录对象包含 `kbId, recordId, title, content, features, version, indexStatus, indexError`。只有 `FAILED` 返回错误原因，其他状态为 `null`。

**导入回执。** 统一返回 `outcome, importId, importedRows, addedRows, errors`。其中 `importedRows` 是该批次首次提交的行数，`addedRows` 是本次请求新增数。下表以两行数据为例。

| 场景 | outcome | importId | importedRows / addedRows | errors |
| --- | --- | --- | --- | --- |
| 首次有效提交 | `IMPORTED` | 新批次 ID | 2 / 2 | `[]` |
| 同库重传相同文件 | `REPLAYED` | 首次批次 ID | 2 / 0 | `[]` |
| 第 3 行缺正文 | `REJECTED` | `null` | 0 / 0 | `[{"row":3,"column":"content","reason":"正文必填"}]` |

工作簿已进入业务校验时，使用 `Result.success(回执)` 承载三种结果，前端按 `outcome` 分支，遇到 `REJECTED` 显示错误表格。对整份工作簿的错误，`row`、`column` 可为 `null`。请求缺少文件、文件字节数超限、库不存在或服务故障走常规错误。工作簿行数或单条问法数量超限走 `REJECTED`。项目通用失败响应的 `data` 为空，前端拦截器会将其转为错误消息。这一约定使页面能直接拿到逐行错误。[统一响应](app/src/main/java/interview/guide/common/result/Result.java) · [异常处理](app/src/main/java/interview/guide/common/exception/GlobalExceptionHandler.java) · [前端请求封装](frontend/src/api/request.ts)

**命中对象。** 返回 `recordId, title, content, matchedRoutes, bestFeature, qaScore, qqScore, score`。`matchedRoutes` 按 QA、QQ 顺序列出达标通道。`bestFeature` 为 `{ordinal, text}`（序号从 1 开始），仅 QA 命中时为 `null`。两个通道分数按第 5 节返回，`score` 为排序用的最终分。

**业务错误。** 复用 HTTP 200 + `Result{code,message,data}`，`code=200` 表示已取得正常业务结果。参数错误用已有 `BAD_REQUEST`，不存在用 `NOT_FOUND`，模型配置不匹配用已有 `PROVIDER_CONFIG_READ_FAILED` 并提示恢复库绑定配置。模型调用沿用已有 AI 错误。记录编辑／重试的版本冲突在本模块约定业务码 409（需补入 `ErrorCode`），提示“记录已更新，请刷新后重试”。前端沿用公共请求客户端显示该提示并保留编辑内容。[项目错误码](app/src/main/java/interview/guide/common/exception/ErrorCode.java)

**页面。** 新增“结构化知识库”列表和独立详情路由。详情能管理手工及导入记录、下载样表、查看导入回执、刷新状态、重试失败记录并调试检索。无记录时显示新增与导入入口，检索空结果显示“没有匹配记录”，服务失败显示错误原因。API、类型、路由常量分别放在 `frontend/src/api/`、`types/`、`constants/routes.ts`。[前端入口](frontend/src/App.tsx) · [路由常量](frontend/src/constants/routes.ts)

## 7. 功能与性能验收

以下是实施后要执行的验收，覆盖正常操作、失败、重试和并发。涉及 PostgreSQL 距离算子、级联和真实 Excel 的用例须走相应的实际存储或上传入口。排序边界用固定向量验证，语义效果用第 8 节的真实模型评测。

| 编号 | 操作 | 可判定的通过条件 |
| --- | --- | --- |
| A1 库与记录 CRUD | 在同一工作区用两个独立浏览器会话。会话一建 A、B 两个空库并各加一条记录，会话二查看两库、修改 A 的记录并改库名／说明，再由会话一刷新。用 B 的路径读取、修改、删除、重试 A 的记录。 | 两次会话看到同一批库、记录和修改结果。两库计数各自正确，单改库名时记录 ID、版本及索引不受影响。跨库操作均返回资源不存在，A 的记录不变。分页读完可以覆盖新增的全部库和记录，最后一页之后返回空列表。 |
| A2 字段与版本 | 同一记录保存两个不同问法，再改标题、正文和其中一个问法，删除另一个。添加重复、空白问法，最后清空。用两份旧表单先后编辑。 | 重开表单能逐项读回，去重保序，清空得到 `[]`。READY 后有 1 QA、0 QQ，仍可由正文命中。分别只改标题、只改正文、只改一个问法，核对新版本模型输入和返回正文均已更新。原值保存不增加版本，相同旧版本的两次有效编辑只有一次写入。 |
| A3 导入成功与拒绝 | 通过真实 `.xlsx` 上传两条，分别含两个问法和零个问法。交换表头顺序、插入空行。另测坏表头、空工作表、公式、超限、含一行有效一行缺正文的文件。 | 有效表导入 2 条，READY 后合计 2 QA、2 QQ，表头不入库。导入的任一条均可手工编辑三个字段。无效文件新增 0、无新任务，页面按第 6 节显示文件错误或带原始行列的回执，修正后能提交。 |
| A4 重传与首次召回 | 同库并发上传同一文件，随后在 B 库再上传。用 A 中独特的原样问法检索，再改或删 A 的记录、重传原文件。 | A 只产生一个成功批次，回执“本次新增”合计等于原行数。B 独立新增。A 首次 READY 就有 QQ 命中且正文正确。重传不覆盖编辑、不复活删除。 |
| A5 分批、失败及补投 | 用 10 个不同问法建记录，在 10+1 的第二批模拟失败。另模拟写库后尚未投递就退出，以及任务领取后超时。 | 失败或重建中均搜不到半成品。恢复后恰有 1 QA、10 QQ。提交第 11 个不同问法应返回字段错误，记录和现有索引保持原值。补投能完成当前版本，自动重试耗尽转 FAILED。页面显示原因，服务修复后手工重试可达 READY。 |
| A6 乱序、删除与隔离 | 编辑处理中记录，让旧任务晚于新任务结束。分别在建索引、导入提交期间删除记录或整库。同时查询另一个有相似正文的库。 | 保存后到新索引就绪期间不返回旧答案。晚到的完成或失败不能覆盖新版本。删除库与导入并发时只有整批提交后随库删除、或导入失败两种结局。无孤立记录、回执或向量，另一库仍能检索自己的正文。 |
| A7 模型与状态 | 改全局默认模型。再将原供应商改为另一个同维模型，用已有库检索、给该库新增记录建索引。随后恢复原配置。 | 单改默认值仍用原绑定。模型不兼容时查询报配置错误，新任务不发布向量。管理页可读，恢复配置后失败记录可重试。库内四类状态数始终能对上记录总数。 |
| A8 排名、边界与异常 | 固定向量制造第 5 节的 A、B 排名，另测仅 QA、仅 QQ、双路、同分不同记录、同分不同问法、恰好达阈值、两路均未达标、空库、模型故障。 | 先按记录聚合再取 K，各条只出现一次。分数、通道、最佳问法与权威正文对应。同分按约定次序。空结果是成功的空数组，依赖故障能在页面区分。 |

### 首版容量、检索耗时与 Excel 可检索时间

以下三项是发布门槛。阶段①用短测尽早发现瓶颈，阶段⑥按同一口径记录实测值与通过情况。

| 编号 | 验收负载 | 通过标准 |
| --- | --- | --- |
| P1 单库容量 | 单库 **10,000 条有效记录**，平均每条 3 个不同问法，问法总数 30,000。 | 所有记录处于 `READY`，当前版本恰有 10,000 个 QA 和 30,000 个 QQ。库详情、分页总数与数据库一致，在该库继续执行 P2。10,000 是首版保证验证的规模，超过该规模仍沿用现有写入规则。 |
| P2 检索耗时 | 在 P1 满量库运行单库 QQ/QA 精确检索，`topK=5`。5 个并发客户端，每个收到结果后发送下一题。预热 20 次后，正式测 200 个不同的中文问题，覆盖应命中和无答案两类。正式请求均须实际调用模型并执行数据库检索。 | **端到端 P95 ≤ 2 秒**。从客户端发出搜索请求，到收到完整命中列表或正常空结果，包含真实问题向量化、数据库排序和正文回表。200 次均须取得正常业务响应，超时或错误即该轮失败。按耗时升序取第 190 个值，另记模型和 SQL 分段耗时用于定位。 |
| P3 Excel 导入后多久能搜到 | 从正常上传入口分别导入 **100 行**和 **1,000 行**的有效新文件，每行 3 个不同问法。两次独立运行，先分别准备 9,900 条和 9,000 条已就绪记录，两份底库均平均每条 3 个问法，导完均达到 P1 规模。 | 从客户端**开始上传**计时，两档均须在 **30 秒内搜到本批至少一条**。100 行须在 **2 分钟内全部可检索**，1,000 行须在 **15 分钟内全部可检索**。上传、解析、排队、模型调用、索引提交和验收查询均计时。 |

**如何证明确实能搜到。** P3 测试文件每行有唯一标题和可由正文回答的独特问法，事先保存对应关系。自上传开始记录时间，每 2 秒检查本批状态，出现首条 `READY` 就用它的问法调用库内搜索。以首次收到含预期 `recordId`、QQ 通道和正确正文的响应作为首条时间。整批计时到全部记录的当前版本均为 `READY`、逐条核对各有 1 QA 和 3 QQ，且抽查问法均已通过真实检索。抽查选首行、中间行、末行和最后就绪的一条（重复项合并），均须在默认 Top 5 返回对应记录、QQ 通道及正确正文。以最后一次验证完成的时间为整批时间。收到导入回执只记为中间时间点。

**复测条件。** 应用、PostgreSQL 16 + pgvector 和 Redis 共用 4 vCPU、8 GiB 内存及 SSD 作为验收参照，压测客户端与应用同一局域网。使用项目默认的真实 DashScope `text-embedding-v3`、1024 维和余弦距离，固定测试数据、模型标识和阈值。P2 与 P3 分开运行，P3 每轮开始时待处理队列为空，文件小于等于 5 MiB，正文每行 100–300 个中文字符。两档文件均须首次成功导入。记录实际资源、消费者数、供应商配额、限流和重试次数。正常运行中的等待及自动重试均计入耗时，有失败记录或超时须保留该轮结果并在修复后重新验收。[开发环境](docker-compose.dev.yml) · [模型与向量配置](app/src/main/resources/application.yml)

**目标依据。** 仓库两份各含 40 个问题的文件 RAG 报告，检索阶段 P95 分别为 207 ms 和 834 ms，语料各只有几十个片段。2 秒为新模块在 4 万个向量、5 个并发客户端下设定的端到端预算，需要在满量库验证。1,000 行在 15 分钟内完成，相当于全程平均每分钟至少处理约 67 条记录、267 个向量。现有消费模板每实例一个消费线程，Redis 一次读多条消息后逐条处理。按本稿每条记录单独编码，3 个问法加 1 个 QA 可在一次模型调用内完成，整表仍需约 1,000 次调用。阶段①用 100 行样表在实验链路测实际吞吐，按等待时间、模型耗时和配额决定新模块所需的消费并发。[文件 RAG 基线](app/src/test/resources/rag-eval/baselines/rag-eval-baseline-1788403462034.md) · [另一组分块测评](app/src/test/resources/rag-eval/baselines/rag-eval-chunk-1200-1788427396556.md) · [消费线程](app/src/main/java/interview/guide/common/async/AbstractStreamConsumer.java) · [消息处理](app/src/main/java/interview/guide/infrastructure/redis/RedisService.java)

## 8. 交付顺序、效果验收与发布

### 排期和交付物

| 阶段 | 交付物 | 进入下一阶段或交付的依据 | 粗估 |
| --- | --- | --- | --- |
| ① 样表与实验 | 脱敏 Excel、带期望记录的中文问句、目标模型上的 A–D 对照报告 | 记录模型配置、单条输入和批次限制、两路阈值、坏例。按 P3 用 100 行短测估算消费能力，准备 P1–P3 的固定数据与计时脚本。 | 1–2 人日 |
| ② 数据与管理后端 | 新业务包、Flyway 迁移、库与记录 CRUD、内容版本校验及 OpenAPI 定义 | A1、A2 的读写、隔离、冲突部分通过，前端可按第 6 节接入。 | 2 人日 |
| ③ 索引与检索 | Redis Stream 生产消费、超时恢复、失败重试、JDBC 精确检索和命中解释 | A2 的索引结果、A5–A8 中与索引和检索有关的场景通过。 | 2–3 人日 |
| ④ Excel | 可下载的样表、按行校验、批量写入、结构化回执与并发去重 | A3、A4、A6 的导入场景通过，表单和工作簿对同样字段生成相同的模型输入。 | 1–2 人日 |
| ⑤ 前端 | 导航与库列表、详情、记录编辑器、导入回执和检索调试 | 在浏览器完成建库 → 手工新增 → 导入 → 编辑两种来源的记录 → 等待就绪 → 检索 → 删除。核对空库、空命中、失败重试和冲突提示。 | 2 人日 |
| ⑥ 联调与发布 | A1–A8 执行记录、P1–P3 实测报告、真实召回评测及回退说明 | 后端测试、前端构建及既有文件上传／问答／面试入口冒烟通过。在真实 PostgreSQL + pgvector、Redis 和目标模型上同时通过第 7 节的三项性能门槛及下述召回效果验收。 | 1–2 人日 |

**合计 9–13 人日。** 按一名熟悉项目的全栈开发者、可用模型和测试环境、单一可信工作区估算。当前产出是开发依据，表内阶段、测试和工期均属计划。

### 如何判定双路召回值得放量

用固定记录集、模型、自然问句和相关记录标注。每题标出一个或多个期望记录，库外问题标空。样本使用稳定的记录键，在导入实验库后映射到 `recordId`。覆盖标题短问、未录入的口语改写、只能从正文定位的事实、零问法、近义易混淆条目和库外问句。用来建 QQ 索引的问法、开发集调参问句均与盲测问句分开，保留集只作终评。已有文件 RAG 的 40 条样本可借用分组及报告格式，新模块另建记录级标注。[现有测评约定](app/src/test/resources/rag-eval/README.md)

| 对照 | 决策 |
| --- | --- |
| A 仅正文，B 标题 + 正文 | 验证标题是否补足正文省略的对象，记录新增、丢失的首位命中。 |
| C 仅 QQ，D 为 B + QQ | 用开发集分别选阈值并冻结。用保留集比较 D 和 B，记录哪类问法增加了正确答案、哪类引入误召。 |
| E 在 D 上增加独立标题向量 | 留给出现明确漏召案例后的实验，首版向量计数按 1 QA + N QQ 验收。 |

对有答案的题，报告 Hit@1（首位正确的题占比）、Recall@5（逐题计算前五命中的相关记录占比再取平均）和 MRR（首个相关记录名次的倒数均值，未命中记 0）。对无答案的题，报告返回了任一条记录的题占比。每项列样本数和分子／分母。**建议放量条件**为 D 的口语改写组相对 B 净增正确首位，整体 Recall@5 持平或改善，库外误召率持平或下降。未达标则记录坏例，调整录入问法或在开发集调参后用新的保留样本复验。QQ 和 QA 两条通道始终属于功能验收范围。

### 联调与上线条件

阶段①记录部署模型、维度、输入与批次限制、pgvector 版本及开发集上选定的 QA、QQ 阈值。阶段⑥沿用同一模型标识、输入模板、数据集版本和运行条件，在发布报告中逐项填写 P1–P3 的目标、实测值及通过情况，并附保留集的召回结果。

先对测试库执行新增表的 Flyway 迁移并导入样表，通过 A1–A8 和 P1–P3 后再开放新模块。观察失败记录数、最老待处理记录等待时间、双路命中分布和查询 P95。回退可部署前一版本，停止新接口的写入及新消费者，保留新增表和回执。修复后恢复消费者，补投待处理任务并验证样例。默认 H2 测试环境关闭了 Flyway。迁移、pgvector 运算和并发场景需在 PostgreSQL 上另验。[迁移与测试环境约定](app/src/main/resources/db/migration/README.md)

## 附录　调研依据与复用取舍

### 项目内可复用的能力

| 当前事实 | 对新模块的影响 | 源码依据 |
| --- | --- | --- |
| 构建只包含 `app`。旧 `knowledge_bases` 每行要求有唯一文件哈希、原始文件名和上传时间。 | 在 `modules/` 新增同级业务包。空库独立建表，可容纳多次导入和手工记录，无需制造占位文件。 | [Gradle 模块](settings.gradle) · [文件知识库实体](app/src/main/java/interview/guide/modules/knowledgebase/model/KnowledgeBaseEntity.java) |
| 文件上传由 Tika 提取整份文本，随后按 token 切块、分批写入 `vector_store`。上传白名单面向 PDF、Word、文本等格式。 | Excel 需要识别表头、行号、单元格内换行。新建按行读取的导入入口，复用文件大小检查等通用能力。 | [格式校验](app/src/main/java/interview/guide/infrastructure/file/FileValidationService.java) · [解析服务](app/src/main/java/interview/guide/modules/knowledgebase/service/KnowledgeBaseParseService.java) · [向量化服务](app/src/main/java/interview/guide/modules/knowledgebase/service/KnowledgeBaseVectorService.java) |
| 旧问答可检索“改写问题”和“原问题”，按向量文档 ID 合并。配置默认关闭两者合并。旧面试题库支持人工加题，有评分标准、难度和追问等字段。 | 本次变化发生在被检索的数据一侧。一个原始问题同时匹配 QQ/QA，并按业务记录 ID 去重。沿用旧文档 ID 去重会把同一答案返回多次。 | [问答检索](app/src/main/java/interview/guide/modules/knowledgebase/service/KnowledgeBaseQueryService.java) · [现有面试题模型](app/src/main/java/interview/guide/modules/knowledgebase/model/CreateKnowledgeBaseQuestionRequest.java) |
| 项目采用 Spring AI 2.0.0。默认配置为 DashScope `text-embedding-v3`、1024 维、余弦距离。现有 Flyway 脚本建立了 `vector_store` 和 HNSW 索引，应用内已有 JDBC 操作向量表的先例。 | 共用数据库、模型注册表与迁移机制，为条目单建向量表。部署时核对实际模型和扩展版本。 | [版本目录](gradle/libs.versions.toml) · [模型注册表](app/src/main/java/interview/guide/common/ai/LlmProviderRegistry.java) · [应用配置](app/src/main/resources/application.yml) · [现有向量迁移](app/src/main/resources/db/migration/V20260723__ensure_pgvector_store.sql) · [向量仓储](app/src/main/java/interview/guide/modules/knowledgebase/repository/VectorRepository.java) |
| 旧模块已有任务领取、失败重试、超时补投和测评报告。前端有知识库管理、问答、面试三个独立使用场景。 | 复用 Redis Stream 模板、恢复思路、React 请求客户端和测评方法。新消费者处理条目版本，新页面使用独立路由，旧库可继续按文件工作。 | [消费模板](app/src/main/java/interview/guide/common/async/AbstractStreamConsumer.java) · [恢复调度](app/src/main/java/interview/guide/modules/knowledgebase/listener/VectorizeRecoveryScheduler.java) · [RAG 测评说明](app/src/test/resources/rag-eval/README.md) · [前端路由](frontend/src/App.tsx) |

### 两个社区论坛提供的验收场景

| 讨论 | 帖子中发生了什么 | 本项目据此验收什么 |
| --- | --- | --- |
| 飞致云 MaxKB 社区，2025-02 | 用户用 Excel 导入约两万条问答，反馈原样输入部分关联问法也搜不到，重新保存个别分段后恢复。另一位参与者在小样本中能命中。帖子未确认根因。[原帖及双方反馈](https://bbs.fit2cloud.com/t/topic/10925) | 选一份包含独特问法的 Excel，等记录变为 `READY`，直接用该问法检索。验证命中通道含 QQ、`recordId` 和正文正确，无需进入编辑页再次保存。再对索引失败的记录重试，检查问法数量和命中结果。 |
| Elastic Discuss，2023-12 | 一位用户追问同一文档的多个向量如何参与排名。答复解释，嵌套 kNN 按最相近的片段给父文档打分，K 统计不同父文档。官方文档还给出了返回最佳片段的 `inner_hits` 示例。[论坛答复](https://discuss.elastic.co/t/dense-search-for-large-documents/349248/5) · [官方检索说明](https://www.elastic.co/docs/solutions/search/vector/knn/nested-knn-search) | 用固定分数做排序测试。假设 A 的两个问法分别得 0.99、0.98，B 的正文得 0.96，三者都过阈值。查前两条应返回 A、B，A 显示得分 0.99 的问法。只取前两个片段再去重会漏掉 B。 |

### GitHub 上哪些实现值得复用

**与需求最接近的是 MaxKB 的分段编辑和 PostgreSQL 检索，能直接在本项目调用的是 Spring AI 与 pgvector-java。** 下表按实际接入方式列出。MaxKB 核对的是 `v2` 分支，FastGPT 核对的是 `main` 分支，均以本次调研时读到的源码为准。

| 项目与实现 | 可复用的做法 | 接入本项目的边界与成本 |
| --- | --- | --- |
| **MaxKB · 人工维护记录** | 官方界面在同一张表单里维护分段标题、正文和关联问题。源码将问题映射到段落，向量来源区分问题、段落和标题。[分段编辑手册](https://docs.fit2cloud.com/maxkb/user_manual/dataset/doclist/) · [数据模型](https://raw.githubusercontent.com/1Panel-dev/MaxKB/v2/apps/knowledge/models/knowledge.py) | 借用表单交互。在本库详情直接新增 Record，一行维护一个 feature。MaxKB 有“库 → 文档 → 分段”和问题关联表，本项目只需“库 → Record”，可将问法保存在记录自己的有序列表中。 |
| **MaxKB · 向量命中归并** | 向量 SQL 先按余弦距离取候选，再用 PostgreSQL 的 `DISTINCT ON (paragraph_id)` 选出每段的最高分，最后按分排序。源码的候选数取 K 的 10 倍，封顶 500。[检索 SQL](https://raw.githubusercontent.com/1Panel-dev/MaxKB/v2/apps/knowledge/sql/embedding_search.sql) | 借用“同一父记录取最佳匹配”的查询思路。首版在目标库的有效记录内精确计算，按 `recordId + kind` 选最佳分，再按记录取 K，同时保留 QA 分、QQ 分和问法序号。候选上限会影响可返回的不同记录数，留到引入近似检索时实测。 |
| **FastGPT · Excel 一行关联多个检索入口** | 模板支持一行提供 `q`、`a` 和多个 `index` 列，源码在同一条数据上保存 `indexes[]`，每项带类型、文本和向量 ID。[模板规范](https://doc.fastgpt.io/guide/dataset/template) · [条目 Schema](https://raw.githubusercontent.com/labring/FastGPT/main/packages/service/core/dataset/data/schema.ts) | 借用“一行一条业务记录，多种问法回到同一答案”的映射。我们的样表保留 `title/content/features` 三列，在一个单元格内按换行读成列表，与手工录入共用写入逻辑。FastGPT 的 TypeScript/Mongo 模型适合作为对照，Java 端可用 POI 直接读单元格。 |
| **pgvector-java · Spring JDBC 参数绑定** | 官方示例用 `PGvector(float[])` 将模型结果绑定到 JDBC 写入和查询参数。项目使用的 Spring AI 2.0.0 也采用该类型。[pgvector-java 的 Spring JDBC 示例](https://github.com/pgvector/pgvector-java#spring-jdbc) · [Spring AI 2.0.0 源码](https://raw.githubusercontent.com/spring-projects/spring-ai/v2.0.0/vector-stores/spring-ai-pgvector-store/src/main/java/org/springframework/ai/vectorstore/pgvector/PgVectorStore.java) | **可直接使用库。** 复用现有模型注册表和 `JdbcTemplate`，专用仓储负责编写记录／版本过滤、分路得分和去重 SQL。按项目现有版本确认编译依赖，距离运算使用本项目约定的 `<=>`。 |
| **RAGFlow · Excel 回归用例** | 上游曾把 XLSX 中间结果里的 HTML 表格交给纯文本问答解析器，导致有效表格产生零个片段。已合并的修复让表格走表格解析，并用真实 XLSX 字节覆盖该路径。[问题记录](https://github.com/infiniflow/ragflow/issues/19174) · [修复与回归测试](https://github.com/infiniflow/ragflow/pull/19198) | 借用测试方法。让一个真正的 `.xlsx` 经过上传入口，内含一行表头、两行数据，分别填两个问法和零个问法。预期导入两条 Record，索引就绪后合计两个 QA、两个 QQ，表头不入库。 |

**实施取舍。** 首版继续在现有应用内开发库与记录 CRUD，复用现有模型、数据库连接和异步消费能力。若直接接入整套外部平台，还要维护外部库／文档 ID 映射，并验证其检索接口能否返回本项目要展示的两个通道分数和最佳问法。上述源码足以确定实现路径，尚未实测它们在本项目中文面试数据上的召回率或接入耗时。
