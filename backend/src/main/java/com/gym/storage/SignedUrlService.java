package com.gym.storage;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 临时签名链接：/api/files/{objectKey}?exp=<epoch>&sig=<hmac>
 *
 * 与 OBS 签名 URL 的行为一致：到期后不可访问（403），且只对签发时的对象键有效。
 */
@Component
public class SignedUrlService {

    private final byte[] secret;
    private final int defaultExpireSeconds;

    public SignedUrlService(@Value("${gym.jwt.secret}") String secret,
                            @Value("${gym.obs.signed-url-expire-seconds:300}") int defaultExpireSeconds) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.defaultExpireSeconds = defaultExpireSeconds;
    }

    public String sign(String objectKey, Integer expireSeconds) {
        int seconds = expireSeconds == null ? defaultExpireSeconds : expireSeconds;
        long exp = Instant.now().getEpochSecond() + seconds;
        String sig = hmac(objectKey + ":" + exp);
        return "/api/files/" + objectKey + "?exp=" + exp + "&sig=" + sig;
    }

    public void verify(String objectKey, long exp, String sig) {
        if (Instant.now().getEpochSecond() > exp) {
            throw new com.gym.common.BizException(40300, "链接已过期，请重新打开");
        }
        if (!hmac(objectKey + ":" + exp).equalsIgnoreCase(sig)) {
            throw new com.gym.common.BizException(40300, "链接签名无效");
        }
    }

    private String hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new com.gym.common.BizException(50000, "签名失败");
        }
    }
}
