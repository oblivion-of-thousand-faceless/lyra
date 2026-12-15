# Three stages: frontend (Vite) → backend (Maven) → JRE with the jar and the built dist.
FROM node:24-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend .
RUN npm run build

FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY backend/pom.xml backend/mvnw backend/
COPY backend/.mvn backend/.mvn
RUN cd backend && ./mvnw -q -DskipTests dependency:go-offline
COPY backend/src backend/src
RUN cd backend && ./mvnw -q -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /build/backend/target/kabinet-*.jar app.jar
COPY --from=web /web/dist /app/frontend
ENV KABINET_FRONTEND_DIR=/app/frontend
ENV KABINET_STORAGE_DIR=/app/data/files
VOLUME ["/app/data"]
EXPOSE 8810
USER 1000
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
