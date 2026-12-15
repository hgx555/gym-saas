package com.gym.storage;

import com.obs.services.ObsClient;
import com.obs.services.model.HttpMethodEnum;
import com.obs.services.model.ObsObject;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 华为云 OBS 存储（gym.storage.type=obs 时启用）。
 *
 * 桶必须私有；读取一律走 createSignedUrl 生成的临时链接，不给公共读。
 * 行为与需求一致：链接过期后不可访问（OBS 返回 403）。
 */
@Component
@ConditionalOnProperty(name = "gym.storage.type", havingValue = "obs")
public class ObsAttachmentStorage implements AttachmentStorage {

    private final ObsClient client;
    private final String bucket;

    public ObsAttachmentStorage(@Value("${gym.storage.obs.endpoint:obs.cn-north-4.myhuaweicloud.com}") String endpoint,
                                @Value("${gym.huawei.ak}") String ak,
                                @Value("${gym.huawei.sk}") String sk,
                                @Value("${gym.obs.bucket}") String bucket) {
        this.client = new ObsClient(ak, sk, endpoint);
        this.bucket = bucket;
    }

    @Override
    public String put(String objectKey, byte[] bytes) {
        try {
            client.putObject(bucket, objectKey, new ByteArrayInputStream(bytes));
            return objectKey;
        } catch (RuntimeException e) {
            throw new com.gym.common.BizException(50000, "上传 OBS 失败：" + e.getMessage());
        }
    }

    @Override
    public byte[] read(String objectKey) {
        throw new com.gym.common.BizException(40000, "OBS 模式下请使用临时签名链接访问附件");
    }

    @Override
    public byte[] readObject(String objectKey) {
        // 后端内部读取 FunctionGraph 定时结果对象，不对外提供下载链接。
        try {
            ObsObject object = client.getObject(bucket, objectKey);
            try (InputStream in = object.getObjectContent()) {
                return in.readAllBytes();
            }
        } catch (RuntimeException | IOException e) {
            throw new com.gym.common.BizException(50000, "读取 OBS 对象失败：" + e.getMessage());
        }
    }

    @Override
    public void delete(String objectKey) {
        try {
            client.deleteObject(bucket, objectKey);
        } catch (RuntimeException e) {
            throw new com.gym.common.BizException(50000, "删除 OBS 附件失败：" + e.getMessage());
        }
    }

    @Override
    public String signedUrl(String objectKey, int seconds) {
        return client.createSignedUrl(HttpMethodEnum.GET, bucket, objectKey, null, seconds, null, null);
    }
}
