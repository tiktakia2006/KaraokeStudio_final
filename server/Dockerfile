FROM node:22-alpine
WORKDIR /app
COPY package.json ./
COPY src ./src
COPY tools ./tools
RUN addgroup -S app && adduser -S app -G app && mkdir -p /data && chown -R app:app /data
USER app
ENV NODE_ENV=production \
    HOST=0.0.0.0 \
    PORT=8080 \
    DB_PATH=/data/karaoke.db \
    RECORDINGS_DIR=/data/recordings \
    BACKUP_DIR=/data/backups \
    SHUTDOWN_GRACE_MS=10000
VOLUME /data
EXPOSE 8080
STOPSIGNAL SIGTERM
HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:8080/ready').then((r) => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))"
CMD ["node", "--disable-warning=ExperimentalWarning", "src/index.js"]
