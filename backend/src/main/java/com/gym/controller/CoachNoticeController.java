package com.gym.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.annotation.RequireRole;
import com.gym.common.BizException;
import com.gym.common.R;
import com.gym.entity.CoachNotice;
import com.gym.mapper.CoachNoticeMapper;
import com.gym.service.CurrentUserService;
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

/** 教练站内通知（新增功能）：门店停业等消息。 */
@Tag(name = "27-教练通知")
@RestController
@RequestMapping("/api/coach-notices")
@RequireRole({"COACH"})
public class CoachNoticeController {

    private final CoachNoticeMapper noticeMapper;
    private final CurrentUserService currentUser;

    public CoachNoticeController(CoachNoticeMapper noticeMapper, CurrentUserService currentUser) {
        this.noticeMapper = noticeMapper;
        this.currentUser = currentUser;
    }

    @Operation(summary = "我的通知")
    @GetMapping
    public R<List<CoachNotice>> list(HttpServletRequest request) {
        Long coachId = currentUser.requireCoachId(request);
        return R.ok(noticeMapper.selectList(new QueryWrapper<CoachNotice>()
                .eq("coach_id", coachId).orderByDesc("id").last("limit 100")));
    }

    @Operation(summary = "未读数量")
    @GetMapping("/unread-count")
    public R<Map<String, Object>> unread(HttpServletRequest request) {
        Long coachId = currentUser.requireCoachId(request);
        Long n = noticeMapper.selectCount(new QueryWrapper<CoachNotice>()
                .eq("coach_id", coachId).eq("is_read", 0));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("unread", n == null ? 0 : n);
        return R.ok(data);
    }

    @Operation(summary = "标记已读")
    @PutMapping("/{id}/read")
    public R<CoachNotice> read(@PathVariable Long id, HttpServletRequest request) {
        Long coachId = currentUser.requireCoachId(request);
        CoachNotice notice = noticeMapper.selectById(id);
        if (notice == null) {
            throw new BizException(40400, "通知不存在");
        }
        if (!notice.getCoachId().equals(coachId)) {
            throw new BizException(40300, "无权操作他人通知");
        }
        noticeMapper.update(null, new UpdateWrapper<CoachNotice>()
                .eq("id", id).set("is_read", 1));
        return R.ok(noticeMapper.selectById(id));
    }
}
