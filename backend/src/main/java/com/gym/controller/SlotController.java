package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.SlotPublishRequest;
import com.gym.entity.CoachSlot;
import com.gym.service.SlotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 教练可约时段（UNIT-08）。 */
@Tag(name = "14-私教时段")
@RestController
@RequestMapping("/api/slots")
public class SlotController {

    private final SlotService slotService;

    public SlotController(SlotService slotService) {
        this.slotService = slotService;
    }

    @Operation(summary = "发布可约时段")
    @PostMapping
    @RequireRole({"COACH", "MANAGER"})
    public R<CoachSlot> publish(@Valid @RequestBody SlotPublishRequest req) {
        return R.ok(slotService.publish(req));
    }

    @Operation(summary = "撤销时段")
    @DeleteMapping("/{id}")
    @RequireRole({"COACH", "MANAGER"})
    public R<CoachSlot> cancel(@PathVariable Long id) {
        return R.ok(slotService.cancel(id));
    }

    @Operation(summary = "时段列表")
    @GetMapping
    public R<List<CoachSlot>> list(@RequestParam(required = false) Long coachId) {
        return R.ok(slotService.list(coachId));
    }
}
