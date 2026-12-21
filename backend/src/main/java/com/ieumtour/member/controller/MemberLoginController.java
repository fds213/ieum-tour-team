package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.dto.MemberLoginRequest;
import com.ieumtour.member.service.MemberLocalLogin;
import com.ieumtour.member.service.MemberSessions;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequiredArgsConstructor
public class MemberLoginController {
    private final MemberLocalLogin login;
    private final CookieCsrfTokenRepository csrf;
    private final JsonMapper mapper;

    /** C-21 자체 로그인에 성공한 뒤에만 기존 세션 번호와 권한, CSRF 값을 바꾼다. */
    @PostMapping(value = "/api/auth/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<Void> login(InputStream body, HttpServletRequest request, HttpServletResponse response) {
        MemberLoginRequest form;
        try {
            form = MemberLoginRequest.from(mapper.readTree(body));
        } catch (JacksonException ex) {
            // 잘못된 JSON에 들어 있던 비밀번호가 개발 환경의 예외 로그에 남지 않게 한다.
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        var member = login.authenticate(form.email(), form.password());
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        MemberSessions.start(request, response, member);
        csrf.saveToken(csrf.generateToken(request), request, response);
        return ApiResponse.ok();
    }
}
