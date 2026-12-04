package com.gym.controller;

import com.gym.storage.AttachmentStorage;
import com.gym.storage.SignedUrlService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 附件下载（UNIT-13）：只接受带 exp + sig 的临时链接，过期或篡改一律 403。
 *
 * 该路径在 WebConfig 中列入白名单：签名本身就是授权，不需要登录态，
 * 行为与 OBS 私有桶的签名 URL 一致（复制链接到浏览器可直接打开）。
 */
@RestController
public class FileController {

    private final AttachmentStorage storage;
    private final SignedUrlService signedUrlService;

    public FileController(AttachmentStorage storage, SignedUrlService signedUrlService) {
        this.storage = storage;
        this.signedUrlService = signedUrlService;
    }

    @GetMapping("/api/files/**")
    public ResponseEntity<byte[]> download(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String objectKey = uri.substring(uri.indexOf("/api/files/") + "/api/files/".length());
        objectKey = UriComponentsBuilder.fromPath(objectKey).build().getPath();

        String expText = request.getParameter("exp");
        String sig = request.getParameter("sig");
        if (expText == null || sig == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        try {
            signedUrlService.verify(objectKey, Long.parseLong(expText), sig);
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        byte[] bytes;
        try {
            bytes = storage.read(objectKey);
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        String fileName = objectKey.substring(objectKey.lastIndexOf('/') + 1);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }
}
