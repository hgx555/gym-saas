package com.gym.domain;

import com.gym.entity.MemberCard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * 卡策略：三类卡的放行与扣减规则集中在这里，便于按教师意见调整（需求假设 A1/A2）。
 *
 * 不依赖数据库与 HTTP，可直接单测。
 */
public final class CardPolicy {

    public static final String CATEGORY_PERIOD = "PERIOD";
    public static final String CATEGORY_COUNT = "COUNT";
    public static final String CATEGORY_VALUE = "VALUE";

    private CardPolicy() {
    }

    /** 是否已过期：到期日当天仍可用，次日失效。 */
    public static boolean isExpired(MemberCard card, LocalDate today) {
        return card.getExpireDate() != null && today.isAfter(card.getExpireDate());
    }

    /**
     * 储值卡单次扣款 = 单次标价 × 折扣，四舍五入到分。
     *
     * 验收：100.00 × 0.80 = 80.00（V1）。
     */
    public static BigDecimal valueCost(MemberCard card) {
        BigDecimal price = card.getSinglePrice() == null ? BigDecimal.ZERO : card.getSinglePrice();
        BigDecimal rate = card.getDiscountRate() == null ? BigDecimal.ONE : card.getDiscountRate();
        return price.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** 次卡是否还有次数。 */
    public static boolean hasTimes(MemberCard card) {
        return card.getRemainTimes() != null && card.getRemainTimes() > 0;
    }
}
