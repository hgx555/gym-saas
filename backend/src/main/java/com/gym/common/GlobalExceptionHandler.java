package com.gym.common;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：所有异常都转成统一响应体，前端不需要 try/catch 各种格式。
 *
 * 原则：**用户输错了要给 40000 的可读提示**，不要一律 50000「服务器内部错误」；
 * 只有真正的程序缺陷才落到 50000。
 * 注意：用户提示里不要暴露数据库语句、堆栈、密钥等敏感信息。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 业务规则不满足 */
    @ExceptionHandler(BizException.class)
    public R<Void> handleBiz(BizException e) {
        log.warn("业务异常 traceId={} msg={}", TraceIdHolder.get(), e.getMessage());
        return R.fail(e.getCode(), e.getMessage());
    }

    /** @Valid 校验失败（请求体字段） */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R<Void> handleValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .orElse("参数不合法");
        return R.fail(40000, msg);
    }

    /** @Validated 校验失败（方法参数，如 @Min） */
    @ExceptionHandler(ConstraintViolationException.class)
    public R<Void> handleConstraint(ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream()
                .findFirst()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .orElse("参数不合法");
        return R.fail(40000, msg);
    }

    /** 路径变量 / 查询参数类型不对，如 /members/abc、coachId=abc */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public R<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return R.fail(40000, "参数 " + e.getName() + " 的值格式不正确");
    }

    /** 缺少必填查询参数，如体测不传 heartRate */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public R<Void> handleMissingParam(MissingServletRequestParameterException e) {
        return R.fail(40000, "缺少必填参数：" + e.getParameterName());
    }

    /** 缺少必填请求头，如核销不传 Idempotency-Key */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public R<Void> handleMissingHeader(MissingRequestHeaderException e) {
        return R.fail(40000, "缺少请求头：" + e.getHeaderName());
    }

    /** 请求体不是合法 JSON / 字段类型不对（如 slotId 传了字符串） */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public R<Void> handleUnreadable(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败 traceId={}：{}", TraceIdHolder.get(), e.getMessage());
        return R.fail(40000, "请求体格式不正确，请检查 JSON 与字段类型");
    }

    /** Content-Type 不支持，如登录用 form 而不是 JSON */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public R<Void> handleMediaType(HttpMediaTypeNotSupportedException e) {
        // 提示里列出该接口真正支持的 Content-Type，别写死误导调用方
        String supported = e.getSupportedMediaTypes().isEmpty()
                ? "" : "，该接口支持：" + e.getSupportedMediaTypes();
        return R.fail(40000, "不支持的内容类型：" + e.getContentType() + supported);
    }

    /** 请求方法不支持，如用 GET 调 POST 接口 */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public R<Void> handleMethod(HttpRequestMethodNotSupportedException e) {
        return R.fail(40000, "该接口不支持 " + e.getMethod() + " 方法");
    }

    /** 接口不存在 */
    @ExceptionHandler(NoHandlerFoundException.class)
    public R<Void> handleNotFound(NoHandlerFoundException e) {
        return R.fail(40400, "接口不存在：" + e.getRequestURL());
    }

    /** 静态资源/路径不存在（Spring 6.1 的 NoResourceFoundException） */
    @ExceptionHandler(NoResourceFoundException.class)
    public R<Void> handleNoResource(NoResourceFoundException e) {
        return R.fail(40400, "接口不存在：" + e.getResourcePath());
    }

    /**
     * 数据完整性约束：唯一键冲突、字段超长等。
     * 业务代码应先行校验并抛 BizException，这里只是兜底 ——
     * 避免把「备注写了 300 字」这种用户错误显示成「服务器内部错误」。
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public R<Void> handleDataIntegrity(DataIntegrityViolationException e) {
        log.warn("数据约束不满足 traceId={}：{}", TraceIdHolder.get(),
                e.getMostSpecificCause() == null ? e.getMessage() : e.getMostSpecificCause().getMessage());
        return R.fail(40900, "数据不符合约束：可能是字段过长、重复或必填项缺失");
    }

    /** 兜底：真正的程序缺陷 */
    @ExceptionHandler(Exception.class)
    public R<Void> handleOther(Exception e) {
        log.error("系统异常 traceId={}", TraceIdHolder.get(), e);
        return R.fail(50000, "服务器内部错误，请稍后重试");
    }
}
