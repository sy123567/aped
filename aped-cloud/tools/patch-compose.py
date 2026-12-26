#!/usr/bin/env python3
from pathlib import Path
p = Path("/workspace/aped-cloud/docker-compose.yml")
text = p.read_text()
text = text.replace(
    "# 目前没有服务向它发消息，先把中间件位子占好，供后续消息接入）+ Eureka + 网关 + 12 个微服务。",
    "# 轨迹/通知经各服务 Outbox 投递到 RabbitMQ）+ Eureka + 网关 + 12 个微服务。",
)
# 去掉业务服务宿主机端口映射
import re
text = re.sub(r"\n    ports:\n      - \"81(0[0-9]|1[01]):81(0[0-9]|1[01])\"", "", text)
# Eureka 默认不暴露；需要看板时自行加 ports
text = text.replace(
    """    ports:
      - "8761:8761"
    depends_on: {}
""",
    """    # 默认不把 Eureka 暴露到宿主机；需要看板时取消下一行注释：
    # ports:
    #   - "8761:8761"
    depends_on: {}
""",
)
# 给业务服务补密钥与 Rabbit 环境变量
needle = "      MYSQL_PASSWORD: aped123\n"
insert = (
    "      MYSQL_PASSWORD: aped123\n"
    "      APED_JWT_SECRET: ${APED_JWT_SECRET:-aped-local-compose-jwt-secret-change-me}\n"
    "      APED_INTERNAL_TOKEN: ${APED_INTERNAL_TOKEN:-aped-local-compose-internal-token}\n"
    "      RABBITMQ_HOST: rabbitmq\n"
    "      RABBITMQ_PORT: 5672\n"
    "      RABBITMQ_USER: aped\n"
    "      RABBITMQ_PASSWORD: aped123\n"
)
text = text.replace(needle, insert)
# gateway / auth 也要 JWT
text = text.replace(
    "      REDIS_HOST: redis\n      REDIS_PORT: 6379\n      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://eureka:8761/eureka/\n      EUREKA_INSTANCE_HOSTNAME: gateway-service\n",
    "      REDIS_HOST: redis\n      REDIS_PORT: 6379\n      APED_JWT_SECRET: ${APED_JWT_SECRET:-aped-local-compose-jwt-secret-change-me}\n      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://eureka:8761/eureka/\n      EUREKA_INSTANCE_HOSTNAME: gateway-service\n",
)
# 业务服务依赖 rabbitmq（有 MYSQL 的那些已经 depends_on mysql/eureka，这里在 common 锚点加不了，逐个服务在 environment 已含 rabbit）
p.write_text(text)
print("compose patched")
print("remaining 81xx ports:", len(re.findall(r'"81\d\d:81\d\d"', text)))
