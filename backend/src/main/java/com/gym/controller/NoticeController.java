package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.MemberNotice;
import com.gym.service.CurrentUserService;
import com.gym.service.NoticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 会员站内通知（新增功能）。 */
@Tag(name = "24-会员通知")
@RestController
@RequestMapping("/api/notices")
@RequireRole({"MEMBER"})
public class NoticeController {

    private final NoticeService noticeService;
    private final CurrentUserService currentUser;

    public NoticeController(NoticeService noticeService, CurrentUserService currentUser) {
        this.noticeService = noticeService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "我的通知")
    @GetMapping
    public R<List<MemberNotice>> list(HttpServletRequest request) {
        return R.ok(noticeService.list(currentUser.requireMemberId(request)));
    }

    @Operation(summary = "未读数量")
    @GetMapping("/unread-count")
    public R<Map<String, Object>> unread(HttpServletRequest request) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("unread", noticeService.unread(currentUser.requireMemberId(request)));
        return R.ok(data);
    }

    @Operation(summary = "标记已读")
    @PutMapping("/{id}/read")
    public R<MemberNotice> read(@PathVariable Long id, HttpServletRequest request) {
        return R.ok(noticeService.markRead(id, currentUser.requireMemberId(request)));
    }
}
