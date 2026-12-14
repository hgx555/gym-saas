package com.gym.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Data;

/**
 * 整班上课确认请求。
 *
 * coachPresent=true：授课教练确认到课，并逐个提交学员到课情况；
 * coachPresent=false：教练原因或不可抗力取消，整班退回课时。
 */
@Data
public class AttendanceSettleRequest {

    @NotNull(message = "请选择教练是否到课")
    private Boolean coachPresent;

    /** COACH_ABSENT 教练原因 / FORCE_MAJEURE 不可抗力（仅 coachPresent=false 时必填） */
    private String cancelReason;

    private String note;

    @Valid
    private List<StudentAttendance> students;

    @Data
    public static class StudentAttendance {

        @NotNull(message = "bookingId 不能为空")
        private Long bookingId;

        @NotNull(message = "请选择学员是否到课")
        private Boolean attended;
    }
}
