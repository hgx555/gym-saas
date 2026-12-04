package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.service.CommissionService;
import com.gym.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 提成与工资预览（UNIT-11）：教练只能看本人。 */
@Tag(name = "17-提成与工资预览")
@RestController
@RequestMapping("/api/commissions")
public class CommissionController {

    private final CommissionService commissionService;
    private final CurrentUserService currentUser;

    public CommissionController(CommissionService commissionService, CurrentUserService currentUser) {
        this.commissionService = commissionService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "工资预览（只读，含云端 traceId）")
    @GetMapping("/preview")
    @RequireRole({"MANAGER", "COACH"})
    public R<Map<String, Object>> preview(@RequestParam(required = false) Long coachId,
                                          @RequestParam(required = false) String period,
                                          HttpServletRequest request) {
        Long targetCoachId = currentUser.resolveCoachId(request, coachId);
        if (targetCoachId == null) {
            throw new com.gym.common.BizException(40000, "请指定 coachId");
        }
        return R.ok(commissionService.preview(targetCoachId, period));
    }

    @Operation(summary = "导出该教练的上课提成（CSV）")
    @GetMapping(value = "/export", produces = "text/csv;charset=UTF-8")
    @RequireRole({"MANAGER"})
    public org.springframework.http.ResponseEntity<byte[]> export(
            @RequestParam Long coachId,
            @RequestParam(required = false) String period) {
        String csv = commissionService.exportTeachingCsv(coachId, period);
        // 带 BOM，Excel 直接双击不乱码
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = csv.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] result = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, result, 0, bom.length);
        System.arraycopy(body, 0, result, bom.length, body.length);

        String filename = "commission-" + coachId + "-" + (period == null ? "current" : period) + ".csv";
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                .body(result);
    }
}
