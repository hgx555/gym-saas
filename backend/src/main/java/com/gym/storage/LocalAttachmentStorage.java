package com.gym.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 本地磁盘存储（默认）：uploads/ 下按对象键落盘，链接由 SignedUrlService 用 HMAC 签发。
 * 行为与 OBS 私有桶一致：300 秒后 403、按对象键隔离。
 */
@Component
@ConditionalOnProperty(name = "gym.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalAttachmentStorage implements AttachmentStorage {

    private final Path root;
    private final SignedUrlService signedUrlService;

    public LocalAttachmentStorage(@Value("${gym.storage.local-dir:uploads}") String dir,
                                  SignedUrlService signedUrlService) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
        this.signedUrlService = signedUrlService;
    }

    @Override
    public String put(String objectKey, byte[] bytes) {
        try {
            Path target = resolve(objectKey);
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            return objectKey;
        } catch (IOException e) {
            throw new com.gym.common.BizException(50000, "附件保存失败");
        }
    }

    @Override
    public byte[] read(String objectKey) {
        try {
            Path target = resolve(objectKey);
            if (!Files.exists(target)) {
                throw new com.gym.common.BizException(40400, "附件不存在");
            }
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw new com.gym.common.BizException(50000, "附件读取失败");
        }
    }

    @Override
    public byte[] readObject(String objectKey) {
        return read(objectKey);
    }

    @Override
    public void delete(String objectKey) {
        try {
            Files.deleteIfExists(resolve(objectKey));
        } catch (IOException e) {
            throw new com.gym.common.BizException(50000, "附件删除失败");
        }
    }

    @Override
    public String signedUrl(String objectKey, int seconds) {
        return signedUrlService.sign(objectKey, seconds);
    }

    private Path resolve(String objectKey) {
        Path target = root.resolve(objectKey).normalize();
        if (!target.startsWith(root)) {
            throw new com.gym.common.BizException(40000, "非法对象键");
        }
        return target;
    }
}
