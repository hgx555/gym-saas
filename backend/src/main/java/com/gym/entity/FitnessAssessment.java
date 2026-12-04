package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 体测档案（表 fitness_assessment）。只追加：每次录入或修改都新增一行，
 * 保证"心率先 101 后改 90"时，101 那条建议仍留在历史里（REQ-F-052）。
 */
@Data
@TableName("fitness_assessment")
public class FitnessAssessment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;

    private LocalDate testDate;

    /** 30~220 */
    private Integer heartRate;

    /** 生成时的建议文本（未超上限时为空） */
    private String adviceText;

    /** 生成建议时的心率，用于历史标注 */
    private Integer adviceHrSnapshot;

    private String objectKey;

    private Long createdBy;

    private LocalDateTime createdAt;
}
