package com.gym.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.CoachCreateRequest;
import com.gym.entity.Coach;
import com.gym.entity.SysUser;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.SysUserMapper;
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

    public CoachAdminController(AuthService authService, CoachMapper coachMapper,
                                SysUserMapper userMapper) {
        this.authService = authService;
        this.coachMapper = coachMapper;
        this.userMapper = userMapper;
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
}
