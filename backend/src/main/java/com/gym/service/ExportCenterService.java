package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.entity.BalanceLedger;
import com.gym.entity.Booking;
import com.gym.entity.CardRefund;
import com.gym.entity.CheckinRecord;
import com.gym.entity.CoachLeave;
import com.gym.entity.FreezeRequest;
import com.gym.entity.Member;
import com.gym.entity.StoreClosure;
import com.gym.mapper.BalanceLedgerMapper;
import com.gym.mapper.BookingMapper;
import com.gym.mapper.CardRefundMapper;
import com.gym.mapper.CheckinRecordMapper;
import com.gym.mapper.CoachLeaveMapper;
import com.gym.mapper.FreezeRequestMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.StoreClosureMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 报表导出中心（新增功能）：会员 / 核销 / 冻结 / 请假 / 停业 / 余额流水，各导一份 CSV。
 * 全部输出 UTF-8（控制器加 BOM），Excel 双击不乱码。
 */
@Service
public class ExportCenterService {

    private final MemberMapper memberMapper;
    private final CheckinRecordMapper checkinMapper;
    private final FreezeRequestMapper freezeMapper;
    private final CoachLeaveMapper leaveMapper;
    private final StoreClosureMapper closureMapper;
    private final BalanceLedgerMapper ledgerMapper;
    private final CardRefundMapper refundMapper;
    private final BookingMapper bookingMapper;

    public ExportCenterService(MemberMapper memberMapper, CheckinRecordMapper checkinMapper,
                               FreezeRequestMapper freezeMapper, CoachLeaveMapper leaveMapper,
                               StoreClosureMapper closureMapper, BalanceLedgerMapper ledgerMapper,
                               CardRefundMapper refundMapper, BookingMapper bookingMapper) {
        this.memberMapper = memberMapper;
        this.checkinMapper = checkinMapper;
        this.freezeMapper = freezeMapper;
        this.leaveMapper = leaveMapper;
        this.closureMapper = closureMapper;
        this.ledgerMapper = ledgerMapper;
        this.refundMapper = refundMapper;
        this.bookingMapper = bookingMapper;
    }

    public String export(String kind) {
        switch (kind == null ? "" : kind) {
            case "members":
                return members();
            case "checkins":
                return checkins();
            case "freezes":
                return freezes();
            case "leaves":
                return leaves();
            case "closures":
                return closures();
            case "ledger":
                return ledger();
            case "refunds":
                return refunds();
            case "bookings":
                return bookings();
            default:
                throw new BizException(40000, "不支持的报表类型：" + kind);
        }
    }

    private String members() {
        StringBuilder csv = new StringBuilder("会员号,姓名,手机号,注册时间\n");
        for (Member m : memberMapper.selectList(new QueryWrapper<Member>().orderByAsc("id"))) {
            csv.append(csv(m.getMemberNo())).append(',').append(csv(m.getName())).append(',')
                    .append(m.getPhone()).append(',')
                    .append(m.getCreatedAt()).append('\n');
        }
        return csv.toString();
    }

    private String checkins() {
        StringBuilder csv = new StringBuilder("核销时间,会员,卡号,消耗类型,金额,次数变化,余额变化,操作人\n");
        for (CheckinRecord r : checkinMapper.selectList(
                new QueryWrapper<CheckinRecord>().orderByDesc("id").last("limit 1000"))) {
            csv.append(r.getCheckinAt()).append(',')
                    .append(r.getMemberId()).append(',')
                    .append(r.getMemberCardId()).append(',')
                    .append(r.getConsumeType()).append(',')
                    .append(money(r.getConsumeAmount())).append(',')
                    .append(r.getTimesBefore() + "→" + r.getTimesAfter()).append(',')
                    .append(money(r.getBalanceBefore()) + "→" + money(r.getBalanceAfter())).append(',')
                    .append(r.getOperatorId()).append('\n');
        }
        return csv.toString();
    }

    private String freezes() {
        StringBuilder csv = new StringBuilder("申请时间,会员,卡ID,开始,结束,天数,状态,原因,审批人\n");
        for (FreezeRequest f : freezeMapper.selectList(
                new QueryWrapper<FreezeRequest>().orderByDesc("id").last("limit 1000"))) {
            csv.append(f.getAppliedAt()).append(',').append(f.getMemberId()).append(',')
                    .append(f.getMemberCardId()).append(',').append(f.getStartDate()).append(',')
                    .append(f.getEndDate()).append(',').append(f.getDays()).append(',')
                    .append(f.getStatus()).append(',').append(csv(f.getReason())).append(',')
                    .append(f.getApprovedBy()).append('\n');
        }
        return csv.toString();
    }

    private String leaves() {
        StringBuilder csv = new StringBuilder("申请时间,教练,开始,结束,状态,原因,驳回原因,审批人\n");
        for (CoachLeave l : leaveMapper.selectList(
                new QueryWrapper<CoachLeave>().orderByDesc("id").last("limit 1000"))) {
            csv.append(l.getAppliedAt()).append(',').append(l.getCoachId()).append(',')
                    .append(l.getStartDate()).append(',').append(l.getEndDate()).append(',')
                    .append(l.getStatus()).append(',').append(csv(l.getReason())).append(',')
                    .append(csv(l.getRejectReason())).append(',').append(l.getApprovedBy()).append('\n');
        }
        return csv.toString();
    }

    private String closures() {
        StringBuilder csv = new StringBuilder("开始,结束,状态,原因,发布人,撤销时间\n");
        for (StoreClosure c : closureMapper.selectList(
                new QueryWrapper<StoreClosure>().orderByDesc("id").last("limit 1000"))) {
            csv.append(c.getStartDate()).append(',').append(c.getEndDate()).append(',')
                    .append(c.getStatus()).append(',').append(csv(c.getReason())).append(',')
                    .append(c.getCreatedBy()).append(',').append(c.getCancelledAt()).append('\n');
        }
        return csv.toString();
    }

    private String ledger() {
        StringBuilder csv = new StringBuilder("时间,卡ID,会员,类型,变动,变动前,变动后,备注\n");
        for (BalanceLedger l : ledgerMapper.selectList(
                new QueryWrapper<BalanceLedger>().orderByDesc("id").last("limit 2000"))) {
            csv.append(l.getCreatedAt()).append(',').append(l.getMemberCardId()).append(',')
                    .append(l.getMemberId()).append(',').append(l.getType()).append(',')
                    .append(money(l.getChangeAmount())).append(',')
                    .append(money(l.getBalanceBefore())).append(',')
                    .append(money(l.getBalanceAfter())).append(',')
                    .append(csv(l.getRemark())).append('\n');
        }
        return csv.toString();
    }

    private String refunds() {
        StringBuilder csv = new StringBuilder("申请时间,卡ID,会员,类型,退款金额,状态,原因,审批人\n");
        for (CardRefund r : refundMapper.selectList(
                new QueryWrapper<CardRefund>().orderByDesc("id").last("limit 1000"))) {
            csv.append(r.getAppliedAt()).append(',').append(r.getMemberCardId()).append(',')
                    .append(r.getMemberId()).append(',').append(r.getType()).append(',')
                    .append(money(r.getRefundAmount())).append(',').append(r.getStatus()).append(',')
                    .append(csv(r.getReason())).append(',').append(r.getApprovedBy()).append('\n');
        }
        return csv.toString();
    }

    private String bookings() {
        StringBuilder csv = new StringBuilder("预约号,会员,教练,状态,开课时间,取消时间,取消原因\n");
        List<Booking> rows = bookingMapper.selectList(
                new QueryWrapper<Booking>().orderByDesc("id").last("limit 1000"));
        for (Booking b : rows) {
            csv.append(b.getBookingNo()).append(',').append(b.getMemberId()).append(',')
                    .append(b.getCoachId()).append(',').append(b.getStatus()).append(',')
                    .append(b.getClassStartAt()).append(',').append(b.getCancelledAt()).append(',')
                    .append(csv(b.getCancelNote())).append('\n');
        }
        return csv.toString();
    }

    /** CSV 转义：含逗号/引号/换行时加引号。 */
    private String csv(String value) {
        if (value == null) {
            return "";
        }
        String v = value.replace("\"", "\"\"");
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            return "\"" + v + "\"";
        }
        return v;
    }

    private String money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
