# 中间件生产化约定

## Redis

- 网关限流使用 Lua 原子脚本完成 `INCR + PEXPIRE`。键按用途、客户端地址和固定窗口分桶，登录入口与业务入口有独立配额。
- JWT 黑名单与口令版本号由 auth-service 写入 Redis，gateway-service 在验签后读取。默认配置在 Redis 认证状态不可用时返回 503，避免缓存故障绕过退出登录和改密失效。只有明确设置 `APED_REDIS_AUTH_FAIL_OPEN=true` 才启用可用性优先的降级策略。
- Compose 强制注入 `REDIS_PASSWORD`，Redis 仅绑定宿主机回环地址并开启 AOF。生产环境应把密码放进密钥管理系统，不提交 `.env`。
- Redis 不是订单、账单或通知的最终数据源。Redis 丢数据后，口令版本会由 auth-service 启动刷库，业务状态仍由 MySQL 和 Outbox 恢复。

## RabbitMQ 与 Outbox

- 业务事务先写本地 Outbox，再由后台 relay 发布到 RabbitMQ。发布确认、返回消息、退避重试和失败状态都落库，避免“数据库成功、消息丢失”。
- 消费者使用手动确认和有限 prefetch。处理成功才 ack，异常消息按重试次数进入延迟队列，超过上限进入死信队列。
- RabbitMQ 只承载轨迹和通知等异步事件。订单、支付和理赔状态仍在同一本地事务中完成，不能用消息最终一致性替代状态机条件更新。

## 配置与验证

- `docker-compose.yml` 不提供数据库、Redis、RabbitMQ、JWT 和内部令牌的弱口令默认值。`.env.example` 只给出占位符。
- CI 会创建独立的 MySQL 数据库和应用账号，再执行完整 Maven 测试。服务间连接通过环境变量注入，便于在容器、预发布和生产环境复用同一镜像。
- 限流、Redis 认证状态和 Outbox 都有独立的故障策略，故障时会记录 traceId，便于从网关日志追到具体业务请求。
