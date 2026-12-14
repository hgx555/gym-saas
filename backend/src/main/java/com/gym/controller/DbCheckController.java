package com.gym.controller;

import com.gym.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数据库自检接口。
 *
 * 用途：装完 MySQL、跑完 schema.sql / seed.sql 之后，用它一次性确认
 *       ① 能连上库  ② 表建齐了  ③ 种子数据灌进去了。
 *
 * 打开 http://localhost:8080/api/system/db-check
 * 成功示例：
 * {"code":0,"data":{"connected":true,"mysqlVersion":"8.0.40","tableCount":14,
 *                   "cardTypeCount":3,"memberCardCount":1,"hint":"数据库就绪"}}
 *
 * 失败时不要暴露堆栈和连接串，只给可操作的中文提示。
 */
@Tag(name = "00-系统自检")
@RestController
@RequestMapping("/api/system")
public class DbCheckController {

    /** schema.sql 里建的表数量，改表结构时同步改这里（14 基础 + 3 拔尖 + 2 请假/通知 + 2 停业/教练通知 + 1 停业时段映射 + 1 余额流水 + 3 退卡/补卡/工资单 + 1 课时购买 = 27） */
    private static final int EXPECTED_TABLES = 27;

    private final JdbcTemplate jdbcTemplate;

    public DbCheckController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Operation(summary = "数据库连通性与初始化数据检查")
    @GetMapping("/db-check")
    public R<Map<String, Object>> dbCheck() {
        try {
            String version = jdbcTemplate.queryForObject("SELECT VERSION()", String.class);
            Integer tableCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'gym'",
                    Integer.class);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("connected", true);
            data.put("mysqlVersion", version);
            data.put("tableCount", tableCount);

            if (tableCount == null || tableCount < EXPECTED_TABLES) {
                data.put("hint", "表数量不足 " + EXPECTED_TABLES + "，请在 gym 库执行 db/schema.sql");
                return R.ok(data);
            }

            Integer cardTypeCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM gym.card_type", Integer.class);
            Integer memberCardCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM gym.member_card", Integer.class);
            data.put("cardTypeCount", cardTypeCount);
            data.put("memberCardCount", memberCardCount);

            if (cardTypeCount == null || cardTypeCount < 3) {
                data.put("hint", "卡类型少于 3 种，请执行 db/seed.sql");
            } else if (memberCardCount == null || memberCardCount < 1) {
                data.put("hint", "缺少演示会员卡，请执行 db/seed.sql");
            } else {
                data.put("hint", "数据库就绪");
            }
            return R.ok(data);

        } catch (Exception e) {
            // 细节只进日志，页面只给可操作提示
            return R.fail(50001,
                    "连不上 MySQL。请依次检查：① 服务 MySQL80 已启动；"
                            + "② backend/src/main/resources/application-local.yml 里的密码正确；"
                            + "③ 已执行 db/schema.sql 建库建表。");
        }
    }
}
