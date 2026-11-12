# syntax=docker/dockerfile:1
# HealthMe 后端镜像（http cluster 与 ws 进程共用，compose 里用 command 区分）
#
# 多阶段：build 阶段（完整镜像自带编译链）编译 better-sqlite3 原生模块，
# 运行阶段只带产物，镜像更小且无编译器。两阶段同为 Debian glibc，ABI 兼容。

FROM node:20 AS build
WORKDIR /app
COPY package.json package-lock.json ./
# 只装生产依赖；better-sqlite3 无匹配 prebuild 时在此源码编译
RUN npm ci --omit=dev --no-audit --no-fund

FROM node:20-bookworm-slim AS runtime
WORKDIR /app
ENV NODE_ENV=production
# git 不需要；curl 仅用于健康检查（slim 无 curl，healthcheck 用 node 实现，故不装任何包）
COPY --from=build /app/node_modules ./node_modules
COPY package.json ./
COPY src ./src
COPY docker/entrypoint.sh ./docker/entrypoint.sh
# 防 Windows 换行污染导致 shebang 失效
RUN sed -i 's/\r$//' docker/entrypoint.sh && chmod +x docker/entrypoint.sh \
    && mkdir -p /app/data && chown -R node:node /app
USER node
EXPOSE 9090 9091 9092
ENTRYPOINT ["./docker/entrypoint.sh"]
CMD ["node", "src/cluster-master.js"]
