# Сборка фронтенда и упаковка в Nginx (контекст сборки — корень репозитория)
FROM mirror.gcr.io/library/node:22-alpine AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm ci --no-audit --no-fund
COPY frontend .
RUN npm run build
ARG APP_VERSION=dev
ARG APP_REVISION=local
RUN node -e 'require("fs").writeFileSync("dist/version.json", JSON.stringify({version:process.argv[1],revision:process.argv[2]}))' "$APP_VERSION" "$APP_REVISION"

FROM mirror.gcr.io/library/nginx:1.30.7-alpine
ARG APP_VERSION=dev
ARG APP_REVISION=local
LABEL org.opencontainers.image.version=$APP_VERSION \
      org.opencontainers.image.revision=$APP_REVISION \
      org.opencontainers.image.source="https://github.com/h1l3xx/info-school"
COPY nginx/nginx.conf /etc/nginx/nginx.conf
COPY --from=build /app/dist /usr/share/nginx/html
