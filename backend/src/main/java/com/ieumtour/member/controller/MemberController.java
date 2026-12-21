package com.ieumtour.member.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.dto.MemberSignupRequest;
import com.ieumtour.member.service.MemberService.MemberMe;
import com.ieumtour.member.service.MemberSignupService.MemberSignupResponse;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.member.service.MemberSessions.MemberSignupPending;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class MemberController {
    private final MemberSessions sessions;

    /** C-20 가입할 계정의 제공자와 이번 폼 번호만 준다. */
    @GetMapping("/api/members/signup-pending")
    public ApiResponse<MemberSignupPending> pending(HttpServletRequest request) {
        return ApiResponse.ok(sessions.form(request.getSession(false)));
    }

    /** C-20 가입 뒤 로그인은 같은 제공자에서 한 번 더 한다. */
    @PostMapping("/api/members")
    public ApiResponse<MemberSignupResponse> signup(HttpServletRequest request, @Valid @RequestBody MemberSignupRequest form) {
        return ApiResponse.ok(sessions.signup(request.getSession(false), form));
    }

    /** 회원 세션을 확인하면서 읽은 표시용 이름과 신청서의 계정 구분값을 돌려준다. */
    @GetMapping("/api/me")
    public ApiResponse<MemberMe> me(@RequestAttribute("memberMe") MemberMe me) {
        return ApiResponse.ok(me);
    }
}
