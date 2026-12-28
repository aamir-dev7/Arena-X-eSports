# Arena X engine — build stage
FROM rust:1.83-slim AS build
WORKDIR /app
COPY Cargo.toml Cargo.lock ./
# Pre-build dependencies so source edits do not re-download the whole crates.io graph.
RUN mkdir src && echo 'fn main() {}' > src/main.rs && cargo build --release && rm -rf src
COPY src ./src
COPY admin-web ./admin-web
RUN touch src/main.rs && cargo build --release

# Runtime stage (rustls is used, so no OpenSSL is needed)
FROM debian:bookworm-slim
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/release/admin-panel /app/admin-panel
COPY --from=build /app/admin-web /app/admin-web

ENV SERVER_HOST=0.0.0.0
EXPOSE 3000

# Required environment:
#   ADMIN_EMAIL, ADMIN_PASSWORD, FIREBASE_API_KEY
#   FIREBASE_SERVICE_ACCOUNT_JSON  (raw service-account key JSON)
#   PORT                          (injected by the host)
CMD ["/app/admin-panel"]
