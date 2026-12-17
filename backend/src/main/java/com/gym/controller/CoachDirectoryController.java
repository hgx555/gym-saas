package com.gym.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.Coach;
import com.gym.mapper.CoachMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 教练下拉选项（会员预约/前台筛选/提成展示用，不包含账号敏感信息）。 */
@Tag(name = "35-教练选项")
@RestController
@RequestMapping("/api/coaches")
@RequireRole({"MEMBER", "RECEPTION", "MANAGER", "COACH"})
public class CoachDirectoryController {

    private final CoachMapper coachMapper;

    public CoachDirectoryController(CoachMapper coachMapper) {
        this.coachMapper = coachMapper;
    }

    @Operation(summary = "教练选项")
    @GetMapping("/options")
    public R<List<Map<String, Object>>> options() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Coach coach : coachMapper.selectList(new QueryWrapper<Coach>().isNull("cancelled_at").orderByAsc("id"))) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", coach.getId());
            item.put("coachNo", coach.getCoachNo());
            item.put("name", coach.getName());
            item.put("level", coach.getLevel());
            result.add(item);
        }
        return R.ok(result);
    }
}
