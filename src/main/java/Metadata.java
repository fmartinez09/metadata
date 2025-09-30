import java.util.Map;

public record Metadata(
        String bucket,
        String object,
        Long size,
        String sha256,
        String contentType,
        String etag,
        Long createdAt,
        Map<String,String> tags
) {}
