# aped-cloud 单服务镜像：多阶段构建（Maven 打包 + JRE 运行）。
# 每个服务用同一个 Dockerfile，只换 MODULE 参数：
#   docker build --build-arg MODULE=order-service -t aped/order-service .
# 构建时用 BuildKit 缓存挂载共享 Maven 本地库，多服务构建不用重复下载依赖。
# 运行期 JVM 参数与 start-all.sh 一致（IPv6 优先 + 堆上限 256m），
# 可在 docker-compose.yml 里用 JAVA_TOOL_OPTIONS 覆盖。
ARG MODULE=eureka-server

FROM maven:3.9.11-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /src
# 必须 COPY . .（整个上下文），不能只拷父 pom + 当前模块——
# 父 pom 的 <modules> 列了全部 14 个模块，Maven 读父 pom 时要求各模块目录都存在，
# 只拷一个模块会报子模块不存在、构建失败（2026-12-09 宋研 Windows 实测，Docker Desktop 28.3.2）。
# 不需要的东西由 .dockerignore 排除（target/、logs/、perf/ 原始压测数据等），上下文保持精简。
COPY . ./
RUN --mount=type=cache,target=/root/.m2 \
    mvn -pl ${MODULE} -am package -DskipTests -B

FROM eclipse-temurin:21-jre
ARG MODULE
WORKDIR /app
COPY --from=build /src/${MODULE}/target/${MODULE}-1.0.0.jar app.jar
ENV JAVA_TOOL_OPTIONS="-Djava.net.preferIPv6Addresses=true -Xmx256m"
ENTRYPOINT ["java", "-jar", "app.jar"]
