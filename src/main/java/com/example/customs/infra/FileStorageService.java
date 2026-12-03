package com.example.customs.infra;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * 文件存储：本地上传目录 / MinIO 二选一（app.storage.type）。
 * 用在客户名单导入、邮件附件这类场景；两种实现返回同一个 storageKey，业务侧不用改。
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    @Value("${app.storage.type:local}")
    private String type;
    @Value("${app.storage.local-dir:./data/files}")
    private String localDir;
    @Value("${app.storage.minio.endpoint:http://127.0.0.1:9000}")
    private String endpoint;
    @Value("${app.storage.minio.access-key:}")
    private String accessKey;
    @Value("${app.storage.minio.secret-key:}")
    private String secretKey;
    @Value("${app.storage.minio.bucket:customs}")
    private String bucket;

    private MinioClient minio;

    public String store(MultipartFile file, String prefix) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("文件为空");
        String name = (prefix == null || prefix.isBlank() ? "file" : prefix) + "-"
                + UUID.randomUUID().toString().substring(0, 8) + "-" + safeName(file.getOriginalFilename());
        if ("minio".equalsIgnoreCase(type)) {
            try {
                return storeMinio(file, name);
            } catch (Exception e) {
                log.warn("MinIO 上传失败，降级到本地目录：{}", e.getMessage());
            }
        }
        return storeLocal(file, name);
    }

    private String storeLocal(MultipartFile file, String name) {
        try {
            Path dir = Path.of(localDir);
            Files.createDirectories(dir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
            return "local:" + name;
        } catch (Exception e) {
            throw new IllegalStateException("本地存储失败：" + e.getMessage(), e);
        }
    }

    private String storeMinio(MultipartFile file, String name) throws Exception {
        if (minio == null) {
            minio = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
        }
        if (!minio.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            minio.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
        try (InputStream in = file.getInputStream()) {
            minio.putObject(PutObjectArgs.builder()
                    .bucket(bucket).object(name)
                    .stream(in, file.getSize(), -1)
                    .contentType(file.getContentType())
                    .build());
        }
        return "minio:" + bucket + "/" + name;
    }

    private static String safeName(String original) {
        String n = original == null ? "upload.bin" : original.replaceAll("[\\\\/:*?\"<>|]", "_");
        return n.length() > 80 ? n.substring(n.length() - 80) : n;
    }
}
