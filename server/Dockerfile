FROM eclipse-temurin:21-jdk-jammy AS builder
WORKDIR /app
COPY assets/release-key.der /app/assets/release-key.der
COPY assets/desk-pup-icon.png /app/assets/desk-pup-icon.png
COPY assets/terrier-parts.png /app/assets/terrier-parts.png
COPY assets/chestnut-parts.png /app/assets/chestnut-parts.png
COPY assets/sesame-parts.png /app/assets/sesame-parts.png
COPY assets/cabin-window.jpg /app/assets/cabin-window.jpg
COPY server /app/server
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates perl && rm -rf /var/lib/apt/lists/* \
 && chmod +x /app/server/build.sh \
 && /app/server/build.sh

FROM eclipse-temurin:21-jre-jammy
WORKDIR /opt/desk-pup-server
COPY --from=builder /app/server/build/desk-pup-server.jar ./desk-pup-server.jar
COPY --from=builder /app/server/build/lib ./lib
ENV DESK_PUP_HOST=0.0.0.0 \
    DESK_PUP_PORT=42735 \
    DESK_PUP_DATA_DIR=/data \
    DESK_PUP_AUTH_MODE=compat
VOLUME ["/data"]
EXPOSE 42735
ENTRYPOINT ["java", "-Xms32m", "-Xmx128m", "-cp", "/opt/desk-pup-server/desk-pup-server.jar:/opt/desk-pup-server/lib/*", "RelayServer"]
