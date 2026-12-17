package com.gym.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.CoachCreateRequest;
import com.gym.dto.CoachLevelRequest;
import com.gym.entity.Coach;
import com.gym.interceptor.AuthInterceptor;
import com.gym.entity.SysUser;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.SysUserMapper;
import com.gym.service.AuditService;
import com.gym.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 店长添加/查看教练账号。 */
@Tag(name = "33-教练管理")
@RestController
@RequestMapping("/api/admin/coaches")
@RequireRole({"MANAGER"})
public class CoachAdminController {

    private final AuthService authService;
    private final CoachMapper coachMapper;
    private final SysUserMapper userMapper;
    private final AuditService auditService;

    public CoachAdminController(AuthService authService, CoachMapper coachMapper,
                                SysUserMapper userMapper, AuditService auditService) {
        this.authService = authService;
        this.coachMapper = coachMapper;
        this.userMapper = userMapper;
        this.auditService = auditService;
    }

    @Operation(summary = "教练列表（店长）")
    @GetMapping
    public R<List<Map<String, Object>>> list() {
        List<Coach> coaches = coachMapper.selectList(new QueryWrapper<Coach>().isNull("cancelled_at").orderByAsc("id"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Coach coach : coaches) {
            SysUser user = coach.getUserId() == null ? null : userMapper.selectById(coach.getUserId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", coach.getId());
            item.put("coachNo", coach.getCoachNo());
            item.put("name", coach.getName());
            item.put("level", coach.getLevel());
            item.put("hourlyFee", coach.getHourlyFee() == null ? "0.00" : coach.getHourlyFee().toPlainString());
            item.put("phone", coach.getPhone());
            item.put("username", user == null ? null : user.getUsername());
            item.put("userId", coach.getUserId());
            result.add(item);
        }
        return R.ok(result);
    }

    @Operation(summary = "添加教练账号（初始密码 123456）")
    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody CoachCreateRequest req) {
        return R.ok(authService.createCoach(req));
    }

    @Operation(summary = "调整教练等级（初级/高级）")
    @PutMapping("/{id}/level")
    public R<Coach> updateLevel(@PathVariable Long id,
                                @Valid @RequestBody CoachLevelRequest req,
                                HttpServletRequest request) {
        Coach coach = coachMapper.selectById(id);
        if (coach == null) {
            throw new com.gym.common.BizException(40400, "教练不存在");
        }
        if (coach.getCancelledAt() != null) {
            throw new com.gym.common.BizException(40900, "该教练账号已注销，不能调整等级");
        }
        String level = req.getLevel() == null ? "" : req.getLevel().trim().toUpperCase();
        if (!"JUNIOR".equals(level) && !"SENIOR".equals(level)) {
            throw new com.gym.common.BizException(40000, "教练等级只能是初级或高级");
        }
        String oldLevel = coach.getLevel();
        coachMapper.update(null, new UpdateWrapper<Coach>()
                .eq("id", id).set("level", level));
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        auditService.record(operatorId, "COACH_LEVEL_UPDATE", "coach", id,
                "coachId=" + id + ",old=" + oldLevel + ",new=" + level);
        return R.ok(coachMapper.selectById(id));
    }
}
