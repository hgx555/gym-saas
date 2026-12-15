package com.gym.storage;

/**
 * 附件存储抽象（UNIT-13）。
 *
 * 两个实现：
 *   local —— 本地磁盘 + 后端 HMAC 签名链接（默认，零依赖，演示可用）
 *   obs   —— 华为云 OBS 私有桶 + SDK 签发临时 URL（gym.storage.type=obs）
 *
 * 上层（AssessmentService）只依赖本接口，切换实现不改业务代码。
 */
public interface AttachmentStorage {

    /** 写入对象，返回对象键。 */
    String put(String objectKey, byte[] bytes);

    /** 读取对象（local 实现用；obs 实现走签名 URL，不经过后端）。 */
    byte[] read(String objectKey);

    /** 后端内部读取对象（如 FunctionGraph 定时结果），不对外提供下载链接。 */
    byte[] readObject(String objectKey);

    /** 删除对象（账号注销清理体测附件时使用；best-effort）。 */
    void delete(String objectKey);

    /**
     * 生成临时访问链接。
     *
     * @param seconds 有效期（秒）
     * @return local 返回相对路径（/api/files/...），obs 返回绝对 URL
     */
    String signedUrl(String objectKey, int seconds);
}
