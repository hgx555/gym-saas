package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 体测附件（表 assessment_attachment）：object_key 唯一，只能经所属档案取签名链接。 */
@Data
@TableName("assessment_attachment")
public class AssessmentAttachment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long assessmentId;

    private String objectKey;

    private String fileName;

    private Long size;

    private String contentType;

    private LocalDateTime createdAt;
}
