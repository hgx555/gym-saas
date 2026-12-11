package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.FitnessAssessment;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.AssessmentService;
import com.gym.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 体测档案与附件（UNIT-13）。 */
@Tag(name = "19-体测档案")
@RestController
@RequestMapping("/api/assessments")
public class AssessmentController {

    private final AssessmentService assessmentService;
    private final CurrentUserService currentUser;

    public AssessmentController(AssessmentService assessmentService, CurrentUserService currentUser) {
        this.assessmentService = assessmentService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "录入体测（一步 multipart：心率、日期、附件一起传）")
    @PostMapping(consumes = "multipart/form-data")
    @RequireRole({"COACH", "RECEPTION", "MANAGER"})
    public R<FitnessAssessment> create(@RequestParam Long memberId,
                                       @RequestParam(required = false) String testDate,
                                       @RequestParam Integer heartRate,
                                       @RequestPart(required = false) MultipartFile file,
                                       HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(assessmentService.create(memberId, testDate, heartRate, file, operatorId));
    }

    @Operation(summary = "修改心率（生成新版本，旧版本保留）")
    @PutMapping("/{id}/heart-rate")
    @RequireRole({"COACH", "RECEPTION", "MANAGER"})
    public R<FitnessAssessment> revise(@PathVariable Long id,
                                       @RequestParam Integer heartRate,
                                       HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(assessmentService.revise(id, heartRate, operatorId));
    }

    @Operation(summary = "体测列表（会员不传 memberId 时返回本人）")
    @GetMapping
    @RequireRole({"COACH", "RECEPTION", "MANAGER", "MEMBER"})
    public R<List<FitnessAssessment>> list(@RequestParam(required = false) Long memberId,
                                           HttpServletRequest request) {
        Long target = currentUser.resolveMemberId(request, memberId);
        return R.ok(assessmentService.listByMember(target));
    }

    @Operation(summary = "档案详情（含附件元数据）")
    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id, HttpServletRequest request) {
        Long actorMemberId = currentUser.memberIdOrNull(request);
        // REQ-F-015：不泄露资源是否存在——会员问不属于自己的档案，一律 40300
        if (actorMemberId != null) {
            FitnessAssessment a = assessmentService.findByIdOrNull(id);
            if (a == null || !actorMemberId.equals(a.getMemberId())) {
                throw new com.gym.common.BizException(40300, "无权查看他人的体测档案");
            }
        }
        return R.ok(assessmentService.detail(id));
    }

    @Operation(summary = "建议与版本历史")
    @GetMapping("/{id}/history")
    public R<List<FitnessAssessment>> history(@PathVariable Long id, HttpServletRequest request) {
        Long actorMemberId = currentUser.memberIdOrNull(request);
        if (actorMemberId != null) {
            FitnessAssessment a = assessmentService.findByIdOrNull(id);
            if (a == null || !actorMemberId.equals(a.getMemberId())) {
                throw new com.gym.common.BizException(40300, "无权查看他人的体测档案");
            }
        }
        return R.ok(assessmentService.history(id));
    }

    @Operation(summary = "取附件临时签名链接（默认 300 秒）")
    @GetMapping("/{id}/attachment-url")
    public R<Map<String, Object>> attachmentUrl(@PathVariable Long id,
                                                @RequestParam(required = false) Integer expiresIn,
                                                HttpServletRequest request) {
        Long actorMemberId = currentUser.memberIdOrNull(request);
        return R.ok(assessmentService.signedUrl(id, actorMemberId, expiresIn));
    }
}
