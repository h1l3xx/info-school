# Сборка фронтенда и упаковка в Nginx (контекст сборки — корень репозитория)
FROM mirror.gcr.io/library/node:22-alpine AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm install --no-audit --no-fund
COPY frontend .
RUN npm run build

FROM mirror.gcr.io/library/nginx:1.27-alpine
COPY nginx/nginx.conf /etc/nginx/nginx.conf
COPY --from=build /app/dist /usr/share/nginx/html
