package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.StoreClosure;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.StoreClosureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 门店停业公告（新增功能，店长）。 */
@Tag(name = "25-门店停业")
@RestController
@RequestMapping("/api/admin/store-closures")
@RequireRole({"MANAGER"})
public class StoreClosureController {

    private final StoreClosureService closureService;

    public StoreClosureController(StoreClosureService closureService) {
        this.closureService = closureService;
    }

    @Operation(summary = "发布停业公告：关闭时段、取消预约退课时、通知全体")
    @PostMapping
    public R<Map<String, Object>> publish(@RequestBody Map<String, String> body, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(closureService.publish(body.get("startDate"), body.get("endDate"),
                body.get("reason"), operatorId));
    }

    @Operation(summary = "停业公告列表")
    @GetMapping
    public R<List<StoreClosure>> list() {
        return R.ok(closureService.list());
    }

    @Operation(summary = "撤销停业公告（可选恢复被关闭的时段；已取消的预约不恢复）")
    @PostMapping("/{id}/cancel")
    public R<Map<String, Object>> cancel(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, Object> body,
                                         HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        boolean restore = body != null && Boolean.TRUE.equals(body.get("restoreSlots"));
        return R.ok(closureService.cancel(id, restore, operatorId));
    }
}
