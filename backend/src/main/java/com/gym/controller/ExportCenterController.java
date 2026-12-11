package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.service.ExportCenterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 报表导出中心（新增功能）：一类报表一个 CSV。 */
@Tag(name = "32-报表导出")
@RestController
@RequestMapping("/api/admin/exports")
@RequireRole({"MANAGER"})
public class ExportCenterController {

    private final ExportCenterService exportService;

    public ExportCenterController(ExportCenterService exportService) {
        this.exportService = exportService;
    }

    @Operation(summary = "导出报表 CSV（members/checkins/freezes/leaves/closures/ledger/refunds/bookings）")
    @GetMapping(value = "/{kind}", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<byte[]> export(@PathVariable String kind) {
        String csv = exportService.export(kind);
        byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, result, 0, bom.length);
        System.arraycopy(body, 0, result, bom.length, body.length);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=" + kind + ".csv")
                .body(result);
    }
}
