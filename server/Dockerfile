# Panadoro self-hosted sync server — zero third-party Python dependencies.
FROM python:3.12-slim

ENV PYTHONUNBUFFERED=1 \
    PANADORO_HOST=0.0.0.0 \
    PANADORO_PORT=8787 \
    PANADORO_DATA_DIR=/data

RUN useradd --system --uid 10001 --home /data --shell /usr/sbin/nologin panadoro \
    && mkdir -p /data /app \
    && chown -R panadoro:panadoro /data /app

WORKDIR /app
COPY panadoro_server.py /app/panadoro_server.py
RUN chmod +x /app/panadoro_server.py

VOLUME ["/data"]
EXPOSE 8787
USER panadoro

HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
    CMD python3 -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8787/api/v1/health', timeout=3)"

ENTRYPOINT ["python3", "/app/panadoro_server.py"]
