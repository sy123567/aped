#!/usr/bin/env python3
"""一次性改各服务 pom / application.yml：接入 aped-common、Flyway、去掉弱密钥默认值。"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

BUSINESS = [
    "auth-service", "order-service", "customer-service", "rate-service",
    "billing-service", "dispatch-service", "task-service", "exception-service",
    "claim-service", "track-service", "report-service", "notify-service",
]
TEST_DB = {
    "auth-service": "aped_auth",
    "order-service": "aped_order",
    "customer-service": "aped_customer",
    "rate-service": "aped_rate",
    "billing-service": "aped_billing",
    "dispatch-service": "aped_dispatch",
    "task-service": "aped_task",
    "exception-service": "aped_exception",
    "claim-service": "aped_claim",
    "track-service": "aped_track",
    "report-service": "aped_report",
    "notify-service": "aped_notify",
}
OUTBOX = {"order-service", "task-service", "exception-service", "claim-service"}
CONSUME = {"track-service", "notify-service"}

COMMON_DEP = """
        <dependency>
            <groupId>com.aped</groupId>
            <artifactId>aped-common</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-mysql</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
"""

AMQP_DEP = """
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-amqp</artifactId>
        </dependency>
"""

JDBC_DEP = """
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-jdbc</artifactId>
        </dependency>
"""


def patch_pom(mod: str) -> None:
    p = ROOT / mod / "pom.xml"
    text = p.read_text()
    if "aped-common" not in text:
        text = text.replace("    </dependencies>", COMMON_DEP + "    </dependencies>", 1)
    if mod in OUTBOX or mod in CONSUME:
        if "spring-boot-starter-amqp" not in text:
            text = text.replace("    </dependencies>", AMQP_DEP + "    </dependencies>", 1)
        if "spring-boot-starter-jdbc" not in text:
            text = text.replace("    </dependencies>", JDBC_DEP + "    </dependencies>", 1)
    # 已有 test 依赖的模块避免重复
    while text.count("spring-boot-starter-test") > 1:
        # 去掉脚本插入的那一份（保留原注释块后的第一份即可：简单做法是删最后一次插入）
        idx = text.rfind("spring-boot-starter-test")
        start = text.rfind("<dependency>", 0, idx)
        end = text.find("</dependency>", idx) + len("</dependency>")
        text = text[:start] + text[end:]
    p.write_text(text)


def patch_yml(mod: str) -> None:
    p = ROOT / mod / "src/main/resources/application.yml"
    text = p.read_text()
    text = text.replace("ddl-auto: update", "ddl-auto: none")
    text = text.replace("password: ${MYSQL_PASSWORD:123456}", "password: ${MYSQL_PASSWORD}")
    text = text.replace(
        "secret: ${APED_JWT_SECRET:aped-dev-secret-please-change-0123456789abcdef}",
        "secret: ${APED_JWT_SECRET}",
    )
    if "flyway:" not in text:
        text = text.replace(
            "  jpa:\n    hibernate:\n      ddl-auto: none\n",
            "  flyway:\n    enabled: true\n    baseline-on-migrate: true\n    baseline-version: 0\n"
            "    locations: classpath:db/migration\n  jpa:\n    hibernate:\n      ddl-auto: none\n",
        )
    extra = []
    if "aped:" not in text:
        extra.append("aped:")
    if "jwt:" not in text:
        extra.append("  jwt:\n    secret: ${APED_JWT_SECRET}")
    if "internal:" not in text:
        extra.append("  internal:\n    token: ${APED_INTERNAL_TOKEN}")
    if mod in OUTBOX:
        extra.append("  outbox:\n    enabled: true\n    poll-ms: 500")
    if mod in CONSUME:
        extra.append("  rabbit:\n    consume: true")
    if extra:
        if not text.endswith("\n"):
            text += "\n"
        # 若已有 aped: 块，只追加缺失键
        if "aped:" in text:
            if "internal:" not in text:
                text += "  internal:\n    token: ${APED_INTERNAL_TOKEN}\n"
            if "jwt:" not in text:
                text += "  jwt:\n    secret: ${APED_JWT_SECRET}\n"
            if mod in OUTBOX and "outbox:" not in text:
                text += "  outbox:\n    enabled: true\n    poll-ms: 500\n"
            if mod in CONSUME and "consume:" not in text:
                text += "  rabbit:\n    consume: true\n"
        else:
            text += "\n".join(extra) + "\n"
    if (mod in OUTBOX or mod in CONSUME) and "rabbitmq:" not in text:
        text = text.replace(
            "spring:\n",
            "spring:\n  rabbitmq:\n    host: ${RABBITMQ_HOST:localhost}\n    port: ${RABBITMQ_PORT:5672}\n"
            "    username: ${RABBITMQ_USER}\n    password: ${RABBITMQ_PASSWORD}\n"
            "    publisher-confirm-type: correlated\n    publisher-returns: true\n"
            "    listener:\n      simple:\n        acknowledge-mode: auto\n        default-requeue-rejected: false\n"
            "        retry:\n          enabled: true\n          max-attempts: 5\n          initial-interval: 500ms\n",
            1,
        )
    if "logging:" not in text:
        text += "logging:\n  pattern:\n    level: \"%5p [${spring.application.name:},%X{traceId:-}]\"\n"
    p.write_text(text)

    test_dir = ROOT / mod / "src/test/resources"
    test_dir.mkdir(parents=True, exist_ok=True)
    (test_dir / "application.yml").write_text(
        """spring:
  datasource:
    url: jdbc:mysql://${MYSQL_HOST:localhost}:${MYSQL_PORT:3306}/""" + TEST_DB[mod] + """?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false
    username: ${MYSQL_USER:root}
    password: ${MYSQL_PASSWORD:123456}
  flyway:
    enabled: true
    baseline-on-migrate: true
    baseline-version: 0
  rabbitmq:
    host: ${RABBITMQ_HOST:localhost}
    port: ${RABBITMQ_PORT:5672}
    username: ${RABBITMQ_USER:aped}
    password: ${RABBITMQ_PASSWORD:aped123}
    publisher-confirm-type: correlated
  cloud:
    discovery:
      enabled: false
eureka:
  client:
    enabled: false
aped:
  jwt:
    secret: test-secret-for-unit-test-only-32bytes!
  internal:
    token: test-internal-token
  outbox:
    enabled: false
"""
    )


def main() -> None:
    for mod in BUSINESS:
        patch_pom(mod)
        patch_yml(mod)
    # gateway 去掉 JWT 默认弱密钥
    gw = ROOT / "gateway-service/src/main/resources/application.yml"
    t = gw.read_text().replace(
        "secret: ${APED_JWT_SECRET:aped-dev-secret-please-change-0123456789abcdef}",
        "secret: ${APED_JWT_SECRET}",
    )
    gw.write_text(t)


if __name__ == "__main__":
    main()
