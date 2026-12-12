# Results UI: Preact SPA + Hono read-only API
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
ARG BASE_PATH=/results
ENV BASE_PATH=$BASE_PATH
RUN npm run build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production
ENV PORT=8090
ENV BASE_PATH=/results
COPY package.json package-lock.json ./
RUN npm ci --omit=dev
COPY server ./server
COPY --from=build /app/dist ./dist
EXPOSE 8090
USER node
CMD ["node", "--import", "tsx", "server/index.ts"]
