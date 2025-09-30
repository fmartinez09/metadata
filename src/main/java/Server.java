import io.javalin.Javalin;
import io.javalin.http.HttpStatus;
import io.minio.*;
import java.util.*;

public class Server {
    public static void main(String[] args) throws Exception {
        String clusterFile = System.getenv().getOrDefault("FDB_CLUSTER_FILE", "");
        String minioUrl    = System.getenv().getOrDefault("MINIO_ENDPOINT","http://localhost:9000");
        String minioKey    = System.getenv().getOrDefault("MINIO_ACCESS_KEY","minio");
        String minioSecret = System.getenv().getOrDefault("MINIO_SECRET_KEY","minio12345");

        MinioClient mc = MinioClient.builder().endpoint(minioUrl)
                .credentials(minioKey, minioSecret).build();

        // ⬇⬇ NO try-with-resources ⬇⬇
        final FdbStore store = new FdbStore(clusterFile);

        var app = Javalin.create(cfg -> {
                    cfg.http.defaultContentType = "application/json";
                })
                .events(ev -> ev.serverStopped(() -> {  // cierra FDB al apagar
                    try { store.close(); } catch (Exception ignore) {}
                }))
                .start(8080);

        // Healthcheck
        app.get("/_health", ctx -> ctx.result("ok"));

        // Manejo global de excepciones con mensaje visible
        app.exception(Exception.class, (e, ctx) -> {
            e.printStackTrace();
            ctx.status(500).result("Internal error: " + e.getClass().getSimpleName() + " -> " + e.getMessage());
        });

        // PUT /o/{tenant}/{id}
        app.put("/o/{tenant}/{id}", ctx -> {
            String tenant = ctx.pathParam("tenant");
            String id     = ctx.pathParam("id");
            Metadata in   = ctx.bodyAsClass(Metadata.class);

            // Validar existencia en MinIO
            try {
                mc.statObject(StatObjectArgs.builder()
                        .bucket(in.bucket()).object(in.object()).build());
            } catch (Exception e) {
                ctx.status(HttpStatus.BAD_REQUEST).result("Blob no existe en MinIO: " + e.getMessage());
                return;
            }

            // Evita nulls
            String etag               = (in.etag() == null) ? "" : in.etag();
            Map<String,String> tags   = (in.tags() == null) ? Map.of() : in.tags();

            Metadata meta = new Metadata(
                    in.bucket(), in.object(), in.size(), in.sha256(), in.contentType(),
                    etag, System.currentTimeMillis(), tags
            );
            store.putMeta(tenant, id, meta);
            ctx.json(meta);
        });

        // GET /o/{tenant}/{id}
        app.get("/o/{tenant}/{id}", ctx -> {
            String tenant = ctx.pathParam("tenant");
            String id     = ctx.pathParam("id");
            store.getMeta(tenant,id).ifPresentOrElse(
                    ctx::json,
                    () -> ctx.status(HttpStatus.NOT_FOUND)
            );
        });

        // HEAD /o/{tenant}/{id}
        app.head("/o/{tenant}/{id}", ctx -> {
            String tenant = ctx.pathParam("tenant");
            String id     = ctx.pathParam("id");
            if (store.getMeta(tenant,id).isPresent()) ctx.status(HttpStatus.OK);
            else ctx.status(HttpStatus.NOT_FOUND);
        });

        // LIST /o/{tenant}?prefix=
        app.get("/o/{tenant}", ctx -> {
            String tenant = ctx.pathParam("tenant");
            String prefix = Optional.ofNullable(ctx.queryParam("prefix")).orElse("");
            var ids = store.listIds(tenant, prefix, 100);
            ctx.json(ids);
        });

        // DELETE /o/{tenant}/{id}
        app.delete("/o/{tenant}/{id}", ctx -> {
            String tenant = ctx.pathParam("tenant");
            String id     = ctx.pathParam("id");
            boolean deleteBlob = Boolean.parseBoolean(
                    Optional.ofNullable(ctx.queryParam("deleteBlob")).orElse("false")
            );

            var m = store.getMeta(tenant,id);
            boolean existed = store.delete(tenant,id);

            if (deleteBlob && m.isPresent()) {
                try {
                    mc.removeObject(RemoveObjectArgs.builder()
                            .bucket(m.get().bucket()).object(m.get().object()).build());
                } catch (Exception e) {
                    e.printStackTrace(); // no revienta el MVP
                }
            }
            ctx.status(existed ? HttpStatus.NO_CONTENT : HttpStatus.NOT_FOUND);
        });

        System.out.println("Meta service on :8080");
    }
}
