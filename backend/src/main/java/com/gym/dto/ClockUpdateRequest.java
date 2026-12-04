package com.gym.dto;

/** 切换模拟时钟的请求体。 */
public class ClockUpdateRequest {

    /** real 或 mock */
    private String mode;

    /** mock 时必填，格式 yyyy-MM-dd 或 yyyy-MM-ddTHH:mm:ss */
    private String fixedDatetime;

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getFixedDatetime() {
        return fixedDatetime;
    }

    public void setFixedDatetime(String fixedDatetime) {
        this.fixedDatetime = fixedDatetime;
    }
}
