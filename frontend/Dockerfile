# 개발(dev)과 운영(prod)을 한 파일의 멀티스테이지로 빌드한다.
#   dev : Node 22 + Vite 개발 서버(소스 마운트 HMR)
#   prod: 정적 빌드(dist/) 뒤 Nginx 로 SPA 제공 + /api 프록시

FROM node:22-alpine AS dev
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

EXPOSE 5173
CMD ["npm", "run", "dev", "--", "--host", "0.0.0.0"]

FROM dev AS build
COPY . .
RUN npm run build

FROM nginx:stable-alpine AS prod
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80
