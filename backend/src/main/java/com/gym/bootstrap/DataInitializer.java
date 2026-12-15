package com.gym.bootstrap;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.entity.Coach;
import com.gym.entity.Member;
import com.gym.entity.SysUser;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.SysUserMapper;
import com.gym.service.CreditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 首次启动时做三件事：
 *   1. 写入 4 个演示账号（seed.sql 按设计不插用户，密码必须 BCrypt 生成）；
 *   2. 绑定关联：member.user_id ← 会员账号，coach.user_id ← 教练账号；
 *   3. 若演示会员还没有课时流水，发放 10 课时，便于演示预约与退课。
 *
 * 已有数据时不做重复写入，避免覆盖真实数据。
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final String DEFAULT_PASSWORD = "123456";
    private static final long DEMO_MEMBER_ID = 1L;
    private static final int DEMO_CREDITS = 10;

    private final SysUserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final CreditService creditService;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(SysUserMapper userMapper, MemberMapper memberMapper, CoachMapper coachMapper,
                           CreditService creditService, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
        this.creditService = creditService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        Long count = userMapper.selectCount(null);
        if (count == null || count == 0) {
            create("manager", "张店长", "MANAGER");
            create("reception", "李前台", "RECEPTION");
            create("coach", "王教练", "COACH");
            create("member", "张三", "MEMBER");
            log.info("已初始化 4 个演示账号（manager/reception/coach/member，密码 {}）", DEFAULT_PASSWORD);
        } else {
            log.info("sys_user 已有 {} 条记录，跳过账号初始化", count);
        }
        // 注意：这里不再“自动恢复”被注销的演示账号。
        // 注销是不可逆的业务动作，重启后端不应该悄悄重建账号。
        // 需要恢复演示环境时，由运维显式执行 db/demo_reset.sql + db/seed.sql
        // （demo_reset 会清空 sys_user，seed 用固定 BCrypt 哈希重建 4 个演示账号）。
        bindMemberAccount();
        bindCoachAccount();

        if (memberMapper.selectById(DEMO_MEMBER_ID) != null && creditService.balance(DEMO_MEMBER_ID) == 0) {
            creditService.change(DEMO_MEMBER_ID, null, DEMO_CREDITS, "ADMIN_GRANT", "演示初始化：赠 10 课时");
            log.info("已为演示会员 id={} 发放 {} 课时", DEMO_MEMBER_ID, DEMO_CREDITS);
        }
    }


    /** 会员账号 → 会员档案（member.user_id）。 */
    private void bindMemberAccount() {
        SysUser user = findByUsername("member");
        Member member = memberMapper.selectById(DEMO_MEMBER_ID);
        if (user != null && member != null && member.getUserId() == null) {
            Long linked = memberMapper.selectCount(new QueryWrapper<Member>().eq("user_id", user.getId()));
            if (linked != null && linked > 0) {
                return;
            }
            member.setUserId(user.getId());
            memberMapper.updateById(member);
            log.info("已绑定 member#{} 与登录账号 {}", member.getId(), user.getUsername());
        }
    }

    /** 教练账号 → 教练档案（coach.user_id），默认绑到王教练 C002。 */
    private void bindCoachAccount() {
        SysUser user = findByUsername("coach");
        Coach coach = coachMapper.selectOne(new QueryWrapper<Coach>()
                .eq("coach_no", "C002").last("limit 1"));
        if (user != null && coach != null && coach.getUserId() == null) {
            Long linked = coachMapper.selectCount(new QueryWrapper<Coach>().eq("user_id", user.getId()));
            if (linked != null && linked > 0) {
                return;
            }
            coach.setUserId(user.getId());
            coachMapper.updateById(coach);
            log.info("已绑定 coach#{}（{}）与登录账号 {}", coach.getId(), coach.getName(), user.getUsername());
        }
    }

    private SysUser findByUsername(String username) {
        return userMapper.selectOne(new QueryWrapper<SysUser>()
                .eq("username", username).last("limit 1"));
    }

    private void create(String username, String realName, String role) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(DEFAULT_PASSWORD));
        user.setRealName(realName);
        user.setRole(role);
        user.setStatus(1);
        user.setDeleted(0);
        userMapper.insert(user);
    }
}
