# 平时先在自己的电脑上 ./mvnw package，这里只负责装进去。
# 装到服务器上时用 JAR_FROM=source：在这里面编译，服务器上不用装 Java，也不会带上本机的 application-local.yml
ARG JAR_FROM=local

FROM scratch AS local
COPY target/*.jar /app.jar

FROM maven:3.9-eclipse-temurin-25 AS source
WORKDIR /src
COPY pom.xml ./
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package && mv target/*.jar /app.jar

FROM ${JAR_FROM} AS jar

# 把 jar 拆开：第三方的库单独一层，每次更新只用传自己的代码；启动也快一些
FROM eclipse-temurin:25-jre AS unpack
WORKDIR /unpack
COPY --from=jar /app.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --destination out

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 --no-create-home --shell /usr/sbin/nologin gforo
WORKDIR /app
COPY --from=unpack /unpack/out/lib ./lib
COPY --from=unpack /unpack/out/app.jar ./
COPY docker-start.sh /usr/local/bin/docker-start.sh

# 内存按容器的上限来分：堆占三成，其余留给类、编译好的代码、网络缓冲。上限在 docker-compose.yml 里改
# TieredStopAtLevel=1：只做快的那一遍编译，少占几十 MB，读帖子和搜索测下来没有变慢
ENV MALLOC_ARENA_MAX=2 \
    JAVA_OPTS="-XX:MaxRAMPercentage=30 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=48m -Xss512k -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080 8081
ENTRYPOINT ["sh", "/usr/local/bin/docker-start.sh"]
