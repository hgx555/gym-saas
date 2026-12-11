package com.gym;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 健身房 SaaS 管理系统 - 启动类。
 *
 * 启动前请确认：
 * 1. MySQL 8 已启动，且已执行 db/schema.sql 建库；
 * 2. backend/src/main/resources/application-local.yml 里填了正确的数据库密码。
 *
 * @EnableScheduling 用于每日 00:05 刷新会员快照（供 08:00 的云函数定时触发器读取）。
 */
@SpringBootApplication
@MapperScan("com.gym.mapper")
@EnableScheduling
public class GymApplication {

    public static void main(String[] args) {
        SpringApplication.run(GymApplication.class, args);
    }
}
