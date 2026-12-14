package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.AssessmentAttachment;
import com.gym.entity.FitnessAssessment;
import com.gym.entity.Member;
import com.gym.mapper.AssessmentAttachmentMapper;
import com.gym.mapper.FitnessAssessmentMapper;
import com.gym.mapper.MemberMapper;
import com.gym.storage.AttachmentStorage;
import com.gym.storage.SignedUrlService;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 体测档案与附件（UNIT-13，REQ-F-050～052）。
 *
 * 档案只追加：修改心率生成新版本行，旧行保留，从而“101 那次的建议与附件”不会被覆盖（V8）。
 * 附件按对象键绑定档案，只能经所属档案取 300 秒临时链接（V7、V13）。
 */
@Service
public class AssessmentService {

    private final FitnessAssessmentMapper assessmentMapper;
    private final AssessmentAttachmentMapper attachmentMapper;
    private final MemberMapper memberMapper;
    private final AttachmentStorage storage;
    private final AuditService auditService;
    private final SysConfigService configService;
    private final TimeService timeService;

    public AssessmentService(FitnessAssessmentMapper assessmentMapper,
                             AssessmentAttachmentMapper attachmentMapper,
                             MemberMapper memberMapper, AttachmentStorage storage,
                             AuditService auditService, SysConfigService configService,
                             TimeService timeService) {
        this.assessmentMapper = assessmentMapper;
        this.attachmentMapper = attachmentMapper;
        this.memberMapper = memberMapper;
        this.storage = storage;
        this.auditService = auditService;
        this.configService = configService;
        this.timeService = timeService;
    }

    @Transactional
    public FitnessAssessment create(Long memberId, String testDate, Integer heartRate,
                                    MultipartFile file, Long operatorId) {
        Member member = memberMapper.selectById(memberId);
        if (member == null) {
            throw new BizException(40400, "会员不存在");
        }
        if (member.getCancelledAt() != null) {
            throw new BizException(40900, "该会员账号已注销，不能录入体测");
        }
        validateHeartRate(heartRate);

        LocalDate date = (testDate == null || testDate.isBlank())
                ? timeService.today() : LocalDate.parse(testDate);

        FitnessAssessment assessment = new FitnessAssessment();
        assessment.setMemberId(memberId);
        assessment.setTestDate(date);
        assessment.setHeartRate(heartRate);
        assessment.setCreatedBy(operatorId);
        applyAdvice(assessment);
        assessmentMapper.insert(assessment);

        if (file != null && !file.isEmpty()) {
            saveAttachment(assessment, file);
        }
        auditService.record(operatorId, "BODYTEST_CREATE", "fitness_assessment", assessment.getId(),
                "memberId=" + memberId + ",heartRate=" + heartRate + ",advice=" + (assessment.getAdviceText() != null));
        return assessment;
    }

    /** 修改心率：新增一个版本行，旧行不动（REQ-F-052）。 */
    @Transactional
    public FitnessAssessment revise(Long id, Integer newHeartRate, Long operatorId) {
        FitnessAssessment old = require(id);
        validateHeartRate(newHeartRate);

        FitnessAssessment assessment = new FitnessAssessment();
        assessment.setMemberId(old.getMemberId());
        assessment.setTestDate(old.getTestDate());
        assessment.setHeartRate(newHeartRate);
        assessment.setCreatedBy(operatorId);
        applyAdvice(assessment);
        assessmentMapper.insert(assessment);
        auditService.record(operatorId, "BODYTEST_REVISE", "fitness_assessment", assessment.getId(),
                "fromId=" + id + ",newHeartRate=" + newHeartRate);
        return assessment;
    }

    public FitnessAssessment require(Long id) {
        FitnessAssessment assessment = assessmentMapper.selectById(id);
        if (assessment == null) {
            throw new BizException(40400, "体测档案不存在");
        }
        return assessment;
    }

    /** 供“不泄露存在性”的判定使用：不存在返回 null，由调用方决定回 40300 还是 40400。 */
    public FitnessAssessment findByIdOrNull(Long id) {
        return assessmentMapper.selectById(id);
    }

    public Map<String, Object> detail(Long id) {
        FitnessAssessment assessment = require(id);
        AssessmentAttachment attachment = attachmentOf(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("assessment", assessment);
        data.put("attachment", attachment);
        return data;
    }

    /** 同一会员同一体测日期的所有版本，按录入顺序。 */
    public List<FitnessAssessment> history(Long id) {
        FitnessAssessment assessment = require(id);
        return assessmentMapper.selectList(new QueryWrapper<FitnessAssessment>()
                .eq("member_id", assessment.getMemberId())
                .eq("test_date", assessment.getTestDate())
                .orderByAsc("id"));
    }

    /** 某会员的体测列表（PAGE-07 列表页）。 */
    public List<FitnessAssessment> listByMember(Long memberId) {
        return assessmentMapper.selectList(new QueryWrapper<FitnessAssessment>()
                .eq("member_id", memberId)
                .orderByDesc("test_date").orderByDesc("id")
                .last("limit 100"));
    }

    /** 取附件签名链接：校验归属（会员只能取本人档案的附件）。 */
    public Map<String, Object> signedUrl(Long assessmentId, Long actorMemberId, Integer expireSeconds) {
        FitnessAssessment assessment = require(assessmentId);
        if (actorMemberId != null && !actorMemberId.equals(assessment.getMemberId())) {
            throw new BizException(40300, "无权访问他人的体测附件");
        }
        AssessmentAttachment attachment = attachmentOf(assessmentId);
        if (attachment == null) {
            throw new BizException(40400, "该档案没有附件");
        }
        // 默认 300 秒；允许演示时传更短的值（上限 300）
        int ttl = (expireSeconds == null || expireSeconds <= 0 || expireSeconds > 300) ? 300 : expireSeconds;
        String url = storage.signedUrl(attachment.getObjectKey(), ttl);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("signedUrl", url);
        data.put("fileName", attachment.getFileName());
        data.put("expiresInSeconds", ttl);
        return data;
    }

    private void saveAttachment(FitnessAssessment assessment, MultipartFile file) {
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String ext = "";
        int dot = original.lastIndexOf('.');
        if (dot >= 0) {
            ext = original.substring(dot);
        }
        String objectKey = "assessments/" + assessment.getId() + "/" + UUID.randomUUID() + ext;
        try {
            storage.put(objectKey, file.getBytes());
        } catch (java.io.IOException e) {
            throw new BizException(50000, "附件读取失败");
        }

        AssessmentAttachment attachment = new AssessmentAttachment();
        attachment.setAssessmentId(assessment.getId());
        attachment.setObjectKey(objectKey);
        attachment.setFileName(original);
        attachment.setSize(file.getSize());
        attachment.setContentType(file.getContentType());
        attachmentMapper.insert(attachment);

        assessment.setObjectKey(objectKey);
        assessmentMapper.updateById(assessment);
    }

    private AssessmentAttachment attachmentOf(Long assessmentId) {
        return attachmentMapper.selectOne(new QueryWrapper<AssessmentAttachment>()
                .eq("assessment_id", assessmentId).orderByDesc("id").last("limit 1"));
    }

    private void validateHeartRate(Integer heartRate) {
        if (heartRate == null || heartRate < 30 || heartRate > 220) {
            throw new BizException(40000, "心率必须在 30~220 之间");
        }
    }

    /** 超过上限才生成建议，并记录生成时的心率（用于历史标注）。 */
    private void applyAdvice(FitnessAssessment assessment) {
        int upper = configService.getInt("BODYTEST.HEART_RATE_UPPER", 100);
        if (assessment.getHeartRate() > upper) {
            assessment.setAdviceText("检测到心率 " + assessment.getHeartRate() + " 次/分，超过建议上限 "
                    + upper + "，建议降低训练强度、延长组间休息，必要时咨询专业人员。本建议非诊疗意见。");
            assessment.setAdviceHrSnapshot(assessment.getHeartRate());
        } else {
            assessment.setAdviceText(null);
            assessment.setAdviceHrSnapshot(null);
        }
    }
}
