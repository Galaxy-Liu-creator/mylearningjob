FROM nginx:1.27-alpine
COPY frontend-nginx.conf /etc/nginx/conf.d/default.conf
COPY frontend-dist /usr/share/nginx/html
RUN find /usr/share/nginx/html -type d -exec chmod 755 {} + && find /usr/share/nginx/html -type f -exec chmod 644 {} +
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=5 CMD wget -q -O - http://127.0.0.1:8080/healthz >/dev/null || exit 1
