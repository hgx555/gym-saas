package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.BizException;
import com.gym.common.R;
import com.gym.dto.MemberCreateRequest;
import com.gym.entity.Member;
import com.gym.service.CurrentUserService;
import com.gym.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 会员档案（UNIT-04）。 */
@Tag(name = "10-会员")
@RestController
@RequestMapping("/api/members")
public class MemberController {

    private final MemberService memberService;
    private final CurrentUserService currentUser;

    public MemberController(MemberService memberService, CurrentUserService currentUser) {
        this.memberService = memberService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "建档")
    @PostMapping
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<Member> create(@Valid @RequestBody MemberCreateRequest req) {
        return R.ok(memberService.create(req));
    }

    /**
     * 按关键字查会员。
     *
     * 归口（REQ-F-014/015）：员工可以查全部，**会员只能查到自己那一条**，
     * 否则会员端会看到其他会员的姓名与手机号。
     */
    @Operation(summary = "按关键字查会员（会员只能看到本人）")
    @GetMapping
    public R<List<Member>> search(@RequestParam(required = false) String keyword,
                                  HttpServletRequest request) {
        List<Member> list = memberService.search(keyword);
        Long selfId = currentUser.memberIdOrNull(request);
        if (selfId != null) {
            list = list.stream().filter(m -> selfId.equals(m.getId())).toList();
        }
        return R.ok(list);
    }

    /** 会员详情：会员只能看本人档案。 */
    @Operation(summary = "会员详情（会员只能看本人）")
    @GetMapping("/{id}")
    public R<Member> detail(@PathVariable Long id, HttpServletRequest request) {
        Long selfId = currentUser.memberIdOrNull(request);
        if (selfId != null && !selfId.equals(id)) {
            throw new BizException(40300, "无权查看他人的会员档案");
        }
        return R.ok(memberService.require(id));
    }
}
