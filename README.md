# Customs · 外贸客户开发系统

> A self-hosted foreign-trade lead system: **public customs data → customer resource lake → email outreach → follow-up & review**. One Spring Boot process, one static console, a modular monolith — no microservices.

一套自己用的外贸客户开发工作台：公开海关数据找客户 → 客户资源库沉淀 → 邮件开发 → 跟进复盘。模块化单体，一套 Spring Boot 进程 + 一个静态控制台。

![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1-6db33f?logo=springboot)
![MySQL](https://img.shields.io/badge/MySQL-8-4479a1?logo=mysql)
![H2](https://img.shields.io/badge/H2-dev-09476b)

---

## Highlights · 项目亮点

- **8 个业务中心**：客户资源、线索采集、邮件营销、客户跟进、数据分析、自动化、团队协作、系统管理。
- **可靠的邮件发送链路**：事务内写 Outbox，轮询/MQ 双模式投递，`campaign_id + contact_id` 唯一索引保证幂等，指数退避重试 + 死信 + 抑制名单 + HMAC 退订。
- **六类权限模型**：`MENU` / `PAGE` / `API` / `DATA` / `FIELD` / `EXPORT`，后端 Ant 规则拦截，敏感操作二次确认，写操作 `@Audited` 审计。
- **中间件全部可选**：Redis、RabbitMQ、MinIO 未启动时自动降级到内存/数据库/本地磁盘，单机开箱即用。
- **去重与合并可追溯**：公司名完全相同或二元组 Jaccard ≥ 0.86 进入人工审核，绝不自动合并；合并留 `customer_merge_log`。
- **61 个 REST 端点**，附带 `SecurityRulesTest` / `CustomerSimilarityTest` 等单测。

## Tech Stack · 技术栈

| Layer | Choice |
| --- | --- |
| Language | Java 17 |
| Framework | Spring Boot 4.1 (WebMVC, Data JPA, Validation, Mail, AOP) |
| Database | H2 file (dev) / MySQL 8 (prod) |
| Cache / MQ / Storage | Redis · RabbitMQ · MinIO（全部可选，自动降级） |
| Frontend | 原生 HTML + CSS + JS 控制台 |
| Infra | Docker Compose 一键起依赖 |

## Architecture · 架构

```mermaid
flowchart TB
    Console[静态控制台<br/>static/index.html] -->|REST| API[Controllers]
    API --> SVC[Services]
    SVC --> JPA[(JPA / MySQL · H2)]
    SVC --> Outbox[(outbox_event)]
    Outbox --> Disp[MailDispatcher<br/>4s poll]
    Disp -->|optional| MQ[(RabbitMQ)]
    Disp --> SMTP[SMTP]
    SVC -.optional.-> Redis[(Redis)]
    SVC -.optional.-> MinIO[(MinIO)]
    Trade[LocalTradeService] --> Kirchner[Kirchner 公开接口]
    Trade --> ImportYeti[ImportYeti API]
```

## Modules · 八个中心

| 中心 | 能力 | 代码 |
| --- | --- | --- |
| 客户资源 | 公司/联系人/域名/电话/社交/标签/跟进，去重审核、合并留痕、共享、软删除 | `customer/` |
| 线索采集 | 公开提单采集与检索（Kirchner + ImportYeti） | `LocalTradeService`, `KirchnerSource`, `lead/` |
| 邮件营销 | 模板、任务快照、幂等消息、Outbox、限速、抑制名单、状态机、死信、退订 | `mail/` |
| 客户跟进 | 跟进记录 + 未来 N 天待办 | `FollowUpController` |
| 数据分析 | 客户漏斗、团队客户数、发送概况 | `dashboard/` |
| 自动化 | Outbox 轮询、卡单恢复、提单缓存刷新 | `MailDispatcher`, `RefreshJob` |
| 团队协作 | 负责人、共享（READ/WRITE）、数据范围过滤 | `CustomerShare`, `CurrentUser` |
| 系统管理 | 账号、角色、六类权限、会话、审计 | `security/`, `audit/` |

## Mail Pipeline · 邮件可靠性设计

```text
创建任务(DRAFT)
  └─ buildTargets：按标签/客户/联系人选人 → 去重 → 跳过未订阅 → campaign_target 快照
开始发送(RUNNING, 单事务)
  ├─ 生成 email_message（唯一索引 campaign_id + contact_id，天然幂等）
  │    └─ 命中全局抑制 → SUPPRESSED
  └─ 写入 outbox_event（避免“库提交了、消息没发出去”）
Outbox 轮询（每 4s，或 MQ 模式投递到 RabbitMQ）
  └─ claim 悲观锁 → 任务状态校验 → 全站/任务限速 → 渲染 → SMTP → markSent / markFailure
      ├─ 临时失败：RETRYING，指数退避，超过 maxRetry → DEAD
      ├─ 550 硬退信：BOUNCED + 自动加入抑制名单
      └─ 退订/投诉：SUPPRESSED，全局生效
```

状态机：`PENDING → QUEUED → SENDING → SENT`，异常 `FAILED / RETRYING / BOUNCED / SUPPRESSED / DEAD`。

> SMTP 接受成功 ≠ 送达。`SENT` 只代表服务商已接收；送达/退信/投诉仍需服务商回执，本系统用 `BOUNCED` 与抑制名单承接退信。

## Quick Start · 快速开始

### 本地开发（默认 H2，免装数据库）

```bash
# JDK 17
./mvnw spring-boot:run
# 或
./mvnw -DskipTests package
java -jar target/customs-0.0.1-SNAPSHOT.jar
```

- 数据库文件：`./data/customs.mv.db`
- 默认 `app.security.enabled=false`；**部署前必须改为 true**
- 默认管理员：`admin / Admin@12345`，首次登录强制改密

### MySQL 模式

```bash
mysql -uroot -p -e "CREATE DATABASE customs DEFAULT CHARSET utf8mb4;"
mysql -uroot -p customs < db/schema-mysql.sql
export DB_URL='jdbc:mysql://127.0.0.1:3306/customs?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai'
export DB_USER=root
export DB_PASSWORD=******
java -jar target/customs-0.0.1-SNAPSHOT.jar --spring.profiles.active=mysql
```

### 一键起依赖

```bash
docker compose up -d   # MySQL 3306 / Redis 6379 / RabbitMQ 5672+15672 / MinIO 9000+9001
```

## Configuration · 配置项

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `app.security.enabled` | `false` | 登录与接口鉴权；生产必须 true |
| `app.security.session-hours` | `12` | 会话有效期 |
| `app.security.max-sessions` | `5` | 单账号最多在线设备数，超出踢最早 |
| `app.cache.type` | `memory` | `memory` / `redis`；Redis 连不上自动降级 |
| `app.mq.enabled` | `false` | true 时由 RabbitMQ 投递，自动声明 `mail.send` / `.retry` / `.dlq` |
| `app.storage.type` | `local` | `local` / `minio` |
| `spring.mail.*` | 空 | `MAIL_HOST/PORT/USERNAME/PASSWORD` 环境变量；未配置时进入模拟发送 |
| `app.mail.daily-limit` | `200` | 全站每日发信上限 |
| `app.mail.rate-per-minute` | `20` | 全站每分钟上限 |

## Data Model · 数据模型要点

- `customer` 与 `contact` 分表：一个公司多个联系人、邮箱、域名、电话、社交账号。
- `contact.email_normalized` 全局唯一；软删除改写为 `email#deleted-<id>` 释放唯一槽位。
- `customer_domain.domain` 唯一，避免两家公司抢同一官网。
- 疑似重复只进 `dedupe_review` 人工审核，**不自动合并**；合并留 `customer_merge_log`。
- 客户软删除（`deleted` + `deleted_at`），支持恢复。

## Testing · 测试

```bash
./mvnw test
```

- `SecurityRulesTest`：PBKDF2 哈希、Ant 权限规则匹配
- `CustomerSimilarityTest`：去重相似度阈值
- `TradeApiTest` / `HsParsingTest` / `PageResultTest`：海关检索、HS 解析、分页
- `SchemaDdlGeneratorTest`：实体导出 MySQL DDL

## Known Limits · 已知限制

1. 控制台为原生 JS，无前端构建链；页面继续增长建议迁 Vue/React。
2. 导入仅支持逗号/Tab 分隔，不解析带引号的复杂 CSV 换行。
3. 未接具体 ESP webhook，退信/投诉以 `BOUNCED` + 抑制名单承接。
4. 海关数据来自公开提单接口，不能等同官方报关数据。
5. 模糊去重为 O(n) 两两比较，客户量 > 2000 后只做同名精确匹配 + 人工审核。

## License

Private project. Code shared for portfolio review only.
