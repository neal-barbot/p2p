FROM maven:3.9.9-eclipse-temurin-17 AS builder
WORKDIR /build

COPY pom.xml mvnw mvnw.cmd /build/
COPY .mvn /build/.mvn
COPY src /build/src
COPY .pi /build/.pi

RUN chmod +x /build/mvnw && /build/mvnw -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app

COPY scripts/requirements-pymupdf4llm.txt /app/requirements-pymupdf4llm.txt

RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 python3-venv \
    && python3 -m venv /opt/pymupdf4llm-venv \
    && /opt/pymupdf4llm-venv/bin/pip install --no-cache-dir \
        -r /app/requirements-pymupdf4llm.txt \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /app/files/public /app/files/private /app/files/avatar /app/files/album/raw /app/files/album/compress /app/files/temp /app/files/wechat /app/files/pdf

COPY --from=builder /build/target/chip-0.0.1-SNAPSHOT.jar /app/app.jar
COPY --from=builder /build/.pi /app/.pi
COPY scripts/pymupdf4llm_to_markdown.py /app/pymupdf4llm_to_markdown.py

EXPOSE 8080

ENV SERVER_PORT=8080 \
    SERVER_SSL_ENABLED=false \
    PYMUPDF4LLM_PYTHON=/opt/pymupdf4llm-venv/bin/python \
    PYMUPDF4LLM_SCRIPT=/app/pymupdf4llm_to_markdown.py \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8

# -Dfile.encoding/-Dsun.jnu.encoding 显式锁 UTF-8：Java 17 默认编码仍跟随 locale，
# 容器/服务器为 POSIX locale 时会把中文（流式回答、上下文文件名）变成乱码
ENTRYPOINT ["java", "-Dfile.encoding=UTF-8", "-Dsun.jnu.encoding=UTF-8", "-jar", "/app/app.jar"]
