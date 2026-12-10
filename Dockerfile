FROM node:22-alpine AS frontend-build
WORKDIR /workspace/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
ARG VITE_API_URL=
ENV VITE_API_URL=${VITE_API_URL}
RUN npm run build

FROM maven:3.9.9-eclipse-temurin-25-alpine AS backend-build
WORKDIR /workspace/backend
COPY backend/pom.xml ./
RUN mvn -B dependency:go-offline
COPY backend/src ./src
COPY --from=frontend-build /workspace/frontend/dist ./src/main/resources/static
RUN mvn -B -DskipTests package

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
RUN apk add --no-cache python3 \
    && addgroup -S app \
    && adduser -S -G app app
COPY --from=backend-build --chown=app:app /workspace/backend/target/url-shortener-0.0.1-SNAPSHOT.jar /app/app.jar
COPY --chown=app:app docker-entrypoint.py /app/docker-entrypoint.py
USER app
EXPOSE 8080
ENTRYPOINT ["python3", "/app/docker-entrypoint.py"]
