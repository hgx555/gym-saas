package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.dto.CoursePurchaseRequest;
import com.gym.entity.CoursePurchase;
import com.gym.entity.Member;
import com.gym.entity.SysUser;
import com.gym.mapper.CoursePurchaseMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.SysUserMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 前台售课（扩展功能）。
 *
 * 业务边界：
 * - 单价与节数由前台手动输入，成交金额 = 单价 × 节数；
 * - 只增加会员课时并写 course_purchase，不触发教练销售提成；
 * - 售课记录按业务时间落库，供店长按天统计营业额；
 * - 会籍冻结期间不能购买课时；
 * - Idempotency-Key 唯一索引防止重复提交产生两条营业额。
 */
@Service
public class CoursePurchaseService {

    private static final Logger log = LoggerFactory.getLogger(CoursePurchaseService.class);
    private static final Set<String> PAYMENT_METHODS =
            Set.of("CASH", "WECHAT", "ALIPAY", "BANK_CARD", "OTHER");
    private static final int MAX_LESSONS = 200;

    private final CoursePurchaseMapper purchaseMapper;
    private final MemberMapper memberMapper;
    private final SysUserMapper userMapper;
    private final CreditService creditService;
    private final FreezeGuardService freezeGuard;
    private final AuditService auditService;
    private final TimeService timeService;

    public CoursePurchaseService(CoursePurchaseMapper purchaseMapper,
                                 MemberMapper memberMapper,
                                 SysUserMapper userMapper,
                                 CreditService creditService,
                                 FreezeGuardService freezeGuard,
                                 AuditService auditService,
                                 TimeService timeService) {
        this.purchaseMapper = purchaseMapper;
        this.memberMapper = memberMapper;
        this.userMapper = userMapper;
        this.creditService = creditService;
        this.freezeGuard = freezeGuard;
        this.auditService = auditService;
        this.timeService = timeService;
    }

    @Transactional
    public CoursePurchase purchase(CoursePurchaseRequest req, Long operatorId, String idempotencyKey) {
        Member member = memberMapper.selectById(req.getMemberId());
        if (member == null) {
            throw new BizException(40400, "会员不存在");
        }
        if (member.getCancelledAt() != null) {
            throw new BizException(40900, "该会员账号已注销，不能购买课时");
        }

        int lessons = req.getLessons();
        if (lessons < 1 || lessons > MAX_LESSONS) {
            throw new BizException(40000, "购买节数应在 1~" + MAX_LESSONS + " 之间");
        }
        BigDecimal unitPrice = req.getUnitPrice() == null
                ? null : req.getUnitPrice().setScale(2, RoundingMode.HALF_UP);
        if (unitPrice == null || unitPrice.signum() <= 0) {
            throw new BizException(40000, "课时单价必须大于 0");
        }
        BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(lessons))
                .setScale(2, RoundingMode.HALF_UP);

        String paymentMethod = normalizePaymentMethod(req.getPaymentMethod());
        String remark = normalizeRemark(req.getRemark());
        String key = normalizeIdempotencyKey(idempotencyKey);

        // 幂等重放：同一请求直接返回原记录，不重复加课时/营业额
        if (key != null) {
            CoursePurchase existing = purchaseMapper.selectOne(new QueryWrapper<CoursePurchase>()
                    .eq("idempotency_key", key).last("limit 1"));
            if (existing != null) {
                if (!existing.getMemberId().equals(req.getMemberId())
                        || !existing.getLessons().equals(lessons)
                        || existing.getAmount().compareTo(amount) != 0) {
                    throw new BizException(40900, "幂等键已被其它售课请求使用，请刷新后重试");
                }
                existing.setCreditBalanceAfter(creditService.balance(member.getId()));
                fillDisplay(existing);
                return existing;
            }
        }

        freezeGuard.ensureNotFrozen(member.getId(), "购买课时");

        CoursePurchase purchase = new CoursePurchase();
        purchase.setMemberId(member.getId());
        purchase.setLessons(lessons);
        purchase.setUnitPrice(unitPrice);
        purchase.setAmount(amount);
        purchase.setPaymentMethod(paymentMethod);
        purchase.setOperatorId(operatorId);
        purchase.setRemark(remark);
        purchase.setIdempotencyKey(key);
        purchase.setCreatedAt(timeService.now());

        try {
            purchaseMapper.insert(purchase);
        } catch (DuplicateKeyException e) {
            // 并发下同一幂等键已写入：不重复加课时，提示刷新
            throw new BizException(40900, "该售课请求已提交，请刷新后查看记录");
        }

        int balanceAfter = creditService.change(member.getId(), null, lessons, "PURCHASE",
                "购买 " + lessons + " 节私教课，单价 " + unitPrice.toPlainString() + " 元");
        purchase.setCreditBalanceAfter(balanceAfter);
        fillDisplay(purchase);

        auditService.record(operatorId, "COURSE_PURCHASE", "course_purchase", purchase.getId(),
                "memberId=" + member.getId() + ",lessons=" + lessons
                        + ",unitPrice=" + unitPrice.toPlainString()
                        + ",amount=" + amount.toPlainString()
                        + ",payment=" + paymentMethod);
        log.info("前台售课 memberId={} lessons={} amount={} operatorId={}",
                member.getId(), lessons, amount.toPlainString(), operatorId);
        return purchase;
    }

    private void fillDisplay(CoursePurchase purchase) {
        Member member = memberMapper.selectById(purchase.getMemberId());
        if (member != null) {
            purchase.setMemberName(member.getName());
            purchase.setMemberNo(member.getMemberNo());
        }
        if (purchase.getOperatorId() != null) {
            SysUser user = userMapper.selectById(purchase.getOperatorId());
            if (user != null) {
                purchase.setOperatorName(user.getRealName());
            }
        }
    }

    private String normalizePaymentMethod(String raw) {
        String value = raw == null || raw.isBlank() ? "CASH" : raw.trim().toUpperCase();
        if (!PAYMENT_METHODS.contains(value)) {
            throw new BizException(40000, "收款方式不正确");
        }
        return value;
    }

    private String normalizeRemark(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 200) {
            throw new BizException(40000, "备注不能超过 200 个字符");
        }
        return value;
    }

    private String normalizeIdempotencyKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 80) {
            throw new BizException(40000, "幂等键长度不能超过 80 个字符");
        }
        return value;
    }
}
