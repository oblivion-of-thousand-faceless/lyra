package app.lyra.kabinet.document;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.config.AppProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Files on disk under a random key; the file name lives only in the database. The directory is
 * app.storage-dir (a volume in Docker). To move to S3 you replace this class, not the controllers.
 */
@Service
public class StorageService {
    private final Path root;
    private final SecureRandom random = new SecureRandom();

    public StorageService(AppProperties props) {
        this.root = Path.of(props.storageDir()).toAbsolutePath().normalize();
    }

    public String store(InputStream in) {
        try {
            Files.createDirectories(root);
            byte[] b = new byte[16];
            random.nextBytes(b);
            String key = HexFormat.of().formatHex(b);
            Files.copy(in, root.resolve(key), StandardCopyOption.REPLACE_EXISTING);
            return key;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "storage failed");
        }
    }

    public Path path(String key) {
        if (!key.matches("[0-9a-f]{32}")) throw ApiException.notFound("file");
        Path p = root.resolve(key);
        if (!Files.exists(p)) throw ApiException.notFound("file");
        return p;
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(root.resolve(key));
        } catch (IOException ignored) {
            // the file is already gone — the metadata is deleted anyway
        }
    }
}
