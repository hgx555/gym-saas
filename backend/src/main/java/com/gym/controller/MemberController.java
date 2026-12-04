package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.MemberCreateRequest;
import com.gym.entity.Member;
import com.gym.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @Operation(summary = "建档")
    @PostMapping
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<Member> create(@Valid @RequestBody MemberCreateRequest req) {
        return R.ok(memberService.create(req));
    }

    @Operation(summary = "按关键字查会员")
    @GetMapping
    public R<List<Member>> search(@RequestParam(required = false) String keyword) {
        return R.ok(memberService.search(keyword));
    }

    @Operation(summary = "会员详情")
    @GetMapping("/{id}")
    public R<Member> detail(@PathVariable Long id) {
        return R.ok(memberService.require(id));
    }
}
