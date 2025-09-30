# --- Etapa de build: compila y genera el fat-jar ---
FROM gradle:8.9-jdk21 AS build
WORKDIR /app
COPY . ./
RUN gradle shadowJar -x test

# --- Etapa FDB: solo para extraer libfdb_c.so ---
FROM foundationdb/foundationdb:7.4.0 AS fdb

# --- Etapa runtime: JRE y libfdb_c.so copiada ---
FROM eclipse-temurin:21-jre

# Copiamos la lib nativa del cliente FDB
COPY --from=fdb /usr/lib/libfdb_c.so /usr/lib/libfdb_c.so

# Variables por defecto
ENV MINIO_ENDPOINT=http://minio:9000 \
    MINIO_ACCESS_KEY=minio \
    MINIO_SECRET_KEY=minio12345 \
    FDB_CLUSTER_FILE=/etc/foundationdb/fdb.cluster

# Copiar el fat-jar construido
COPY --from=build /app/build/libs/*-all.jar /app/app.jar

# Entrypoint + preparación
COPY docker/entrypoint.sh /entrypoint.sh
RUN chmod +x /entrypoint.sh && mkdir -p /etc/foundationdb

EXPOSE 8080
ENTRYPOINT ["/entrypoint.sh"]
