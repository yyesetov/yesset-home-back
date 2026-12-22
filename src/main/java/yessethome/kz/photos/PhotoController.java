package yessethome.kz.photos;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.auth.AdminOnly;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.AuditLog;
import yessethome.kz.common.Db;
import yessethome.kz.common.YessetProperties;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.UUID;

/**
 * Product photos: raw JPEG in, {@code {id, url}} out. Files live on local disk under {@code yesset.photos.dir};
 * swap {@link #store}/{@link #file} for R2/S3 when deploying to several machines.
 */
@RestController
@RequestMapping("/api/v1/photos")
public class PhotoController {

    public record Photo(String id, String url) {}

    static final int MAX_BYTES = 4_000_000;

    private final JdbcClient jdbc;
    private final AuditLog audit;
    private final Path dir;
    private final String urlPrefix;

    public PhotoController(JdbcClient jdbc, AuditLog audit, YessetProperties props) throws IOException {
        this.jdbc = jdbc;
        this.audit = audit;
        this.dir = Path.of(props.photos().dir()).toAbsolutePath().normalize();
        this.urlPrefix = props.photos().urlPrefix().replaceAll("/+$", "");
        Files.createDirectories(dir);
    }

    @PostMapping
    @Transactional
    public ResponseEntity<Photo> upload(@AdminOnly AuthUser user, HttpServletRequest request) throws IOException {
        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith(MediaType.IMAGE_JPEG_VALUE)) {
            throw new ApiException(415, "unsupported_media_type", "Нужен JPEG.");
        }
        if (request.getContentLengthLong() > MAX_BYTES) throw tooLarge();
        byte[] bytes;
        try (InputStream in = request.getInputStream()) {
            bytes = in.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw tooLarge();
        // trust the bytes, not the header: every JPEG starts with FF D8 FF
        if (bytes.length < 3 || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8 || (bytes[2] & 0xFF) != 0xFF) {
            throw new ApiException(415, "unsupported_media_type", "Нужен JPEG.");
        }

        UUID id = UUID.randomUUID();
        String key = id + ".jpg";
        store(key, bytes);
        jdbc.sql("insert into photos (id, storage_key, size, created_by, created_at) values (:id, :key, :size, :by, :at)")
                .param("id", id).param("key", key).param("size", bytes.length).param("by", user.id())
                .param("at", Db.ts(Db.now()))
                .update();
        audit.record(user.id(), "photo.upload", "photo", id.toString(), "size=" + bytes.length);
        return ResponseEntity.status(HttpStatus.CREATED).body(new Photo(id.toString(), urlPrefix + "/" + id));
    }

    /** Public: buyers' catalog shows these. Immutable — a new photo always gets a new id. */
    @GetMapping("/{photoId}")
    public ResponseEntity<Resource> get(@PathVariable String photoId) {
        UUID id;
        try {
            id = UUID.fromString(photoId);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFoundFem("Фотография");
        }
        Path f = file(id + ".jpg");
        if (!Files.isRegularFile(f)) throw ApiException.notFoundFem("Фотография");
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(new FileSystemResource(f));
    }

    private void store(String key, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(dir, "upload-", ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, file(key), StandardCopyOption.ATOMIC_MOVE);
    }

    private Path file(String key) {
        return dir.resolve(key);
    }

    private static ApiException tooLarge() {
        return new ApiException(413, "payload_too_large", "Фото больше 4 МБ.");
    }
}
