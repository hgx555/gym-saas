package com.gym.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.common.BizException;
import com.huaweicloud.sdk.core.auth.BasicCredentials;
import com.huaweicloud.sdk.core.auth.ICredential;
import com.huaweicloud.sdk.core.exception.ConnectionException;
import com.huaweicloud.sdk.core.exception.RequestTimeoutException;
import com.huaweicloud.sdk.core.exception.ServiceResponseException;
import com.huaweicloud.sdk.functiongraph.v2.FunctionGraphClient;
import com.huaweicloud.sdk.functiongraph.v2.model.InvokeFunctionRequest;
import com.huaweicloud.sdk.functiongraph.v2.model.InvokeFunctionResponse;
import com.huaweicloud.sdk.functiongraph.v2.region.FunctionGraphRegion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 华为云函数工作流调用客户端（UNIT-10，REQ-IF-001）。
 *
 * 关键约定：
 *   1. withXCFFRequestVersion("v1") 必设，否则返回纯文本；
 *   2. withFunctionUrn 必传（官方示例省略，照抄会 404）；
 *   3. 函数返回的 body 是一段 JSON 字符串，需要二次解析；
 *   4. 任何失败都不降级为本地估算（REQ-RULE-09），统一抛 50002/40900。
 */
@Component
public class CloudFunctionClient {

    private static final Logger log = LoggerFactory.getLogger(CloudFunctionClient.class);

    private final String region;
    private final String ak;
    private final String sk;
    private final String projectId;
    private final String commissionFunction;
    private final String reminderFunction;
    private final ObjectMapper objectMapper;

    private volatile FunctionGraphClient client;

    public CloudFunctionClient(@Value("${gym.huawei.region:cn-north-4}") String region,
                               @Value("${gym.huawei.ak:}") String ak,
                               @Value("${gym.huawei.sk:}") String sk,
                               @Value("${gym.huawei.project-id:}") String projectId,
                               @Value("${gym.huawei.function-commission:fn-commission}") String commissionFunction,
                               @Value("${gym.huawei.function-reminder:fn-reminder-daily}") String reminderFunction,
                               ObjectMapper objectMapper) {
        this.region = region;
        this.ak = ak;
        this.sk = sk;
        this.projectId = projectId;
        this.commissionFunction = commissionFunction;
        this.reminderFunction = reminderFunction;
        this.objectMapper = objectMapper;
    }

    public JsonNode invokeCommission(java.util.Map<String, Object> event) {
        return invoke(commissionFunction, event);
    }

    public JsonNode invokeReminder(java.util.Map<String, Object> event) {
        return invoke(reminderFunction, event);
    }

    /** true 表示 AK/SK 与 project-id 都已配置，可以真正发起调用。 */
    public boolean configured() {
        return notBlank(ak) && notBlank(sk) && notBlank(projectId);
    }

    private JsonNode invoke(String functionName, java.util.Map<String, Object> event) {
        if (!configured()) {
            throw new BizException(50002,
                    "未配置华为云 AK/SK 或 project-id（backend/src/main/resources/application-local.yml）");
        }

        String urn = String.format("urn:fss:%s:%s:function:default:%s:latest", region, projectId, functionName);
        InvokeFunctionRequest request = new InvokeFunctionRequest();
        request.withFunctionUrn(urn);
        request.withXCFFRequestVersion("v1");
        request.withBody(event);

        long start = System.currentTimeMillis();
        try {
            InvokeFunctionResponse response = getClient().invokeFunction(request);
            long cost = System.currentTimeMillis() - start;

            Object raw = response.getResult();
            String body = raw == null ? null : String.valueOf(raw);
            if (body == null || body.isBlank()) {
                throw new BizException(50002, "云函数返回空结果（请检查函数是否 return 了 dict）");
            }
            log.info("云函数调用成功 function={} cost={}ms requestId={} body={}",
                    functionName, cost, response.getXCffRequestId(), body);

            JsonNode node = objectMapper.readTree(body);
            if (!node.path("ok").asBoolean(false)) {
                throw new BizException(40900, "云端计算失败：" + node.path("error").asText("未知原因"));
            }
            return node;
        } catch (BizException e) {
            throw e;
        } catch (RequestTimeoutException e) {
            throw new BizException(50002, "云函数调用超时，请稍后重试");
        } catch (ConnectionException e) {
            throw new BizException(50002, "连不上华为云，请检查网络、AK/SK 与区域配置");
        } catch (ServiceResponseException e) {
            log.warn("云函数返回错误 status={} code={}", e.getHttpStatusCode(), e.getErrorCode());
            throw new BizException(50002,
                    "云函数调用失败（HTTP " + e.getHttpStatusCode() + " / " + e.getErrorCode() + "）");
        } catch (Exception e) {
            log.warn("云函数返回解析失败", e);
            throw new BizException(50002, "云函数返回格式异常");
        }
    }

    private FunctionGraphClient getClient() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    ICredential auth = new BasicCredentials().withAk(ak).withSk(sk);
                    client = FunctionGraphClient.newBuilder()
                            .withCredential(auth)
                            .withRegion(FunctionGraphRegion.valueOf(region))
                            .build();
                }
            }
        }
        return client;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
