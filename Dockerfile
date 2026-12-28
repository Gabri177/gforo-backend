# 先在自己的电脑上 ./mvnw package，这里只负责装进去

# 把 jar 拆开：第三方的库单独一层，每次更新只用传自己的代码；启动也快一些
FROM eclipse-temurin:25-jre AS unpack
WORKDIR /unpack
COPY target/*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --destination out

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 --no-create-home --shell /usr/sbin/nologin gforo
WORKDIR /app
COPY --from=unpack /unpack/out/lib ./lib
COPY --from=unpack /unpack/out/app.jar ./
COPY docker-start.sh /usr/local/bin/docker-start.sh

# 内存按容器的上限来分：堆占三成半，其余留给类、编译好的代码、网络缓冲。上限在 docker-compose.yml 里改
ENV MALLOC_ARENA_MAX=2 \
    JAVA_OPTS="-XX:MaxRAMPercentage=35 -XX:+UseSerialGC -XX:ReservedCodeCacheSize=64m -Xss512k -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080 8081
ENTRYPOINT ["sh", "/usr/local/bin/docker-start.sh"]
