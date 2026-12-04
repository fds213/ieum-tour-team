package com.ieumtour.member.service;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 새 비밀번호 규칙 [가정](docs/api/member.md 1.4) 가운데 저장된 비밀번호를 보지 않는 것 — 길이·글자·아이디와 같음. 화면
 * (frontend/src/utils/validation.js 의 adminPasswordProblem)과 같은 차례·같은 문장으로 본다.
 *
 * <ul>
 *   <li>10자 이상 64자 이하. 섞어 쓰기는 요구하지 않는다 — 길이가 더 효과적이다(NIST SP 800-63B).
 *   <li>영문·숫자·키보드 특수문자(ASCII의 보이는 글자 {@code !}–{@code ~})만. 한글과 빈칸은 받지 않는다. BCrypt는 앞의 72바이트만 보고
 *       해시를 만들 때 72바이트가 넘으면 오류를 내는데, 이 규칙이면 64바이트를 넘지 않는다.
 * </ul>
 */
final class AdminPasswordRule {

    static final int MIN_LENGTH = 10;
    static final int MAX_LENGTH = 64;

    /** 새 비밀번호가 지금 비밀번호와 같을 때의 이유. 지금 비밀번호가 맞은 뒤에만 본다(member.md A-01 비밀번호 바꾸기의 확인 순서 ③). */
    static final String SAME_AS_CURRENT = "지금 비밀번호와 다른 비밀번호를 입력해 주세요.";

    private static final Pattern ALLOWED = Pattern.compile("[\\x21-\\x7E]+");

    private AdminPasswordRule() {}

    /** 규칙에 어긋나면 그 이유(화면에 그대로 보이는 문장), 맞으면 빈 값. */
    static Optional<String> problem(String newPassword, String loginId) {
        if (newPassword.length() < MIN_LENGTH || newPassword.length() > MAX_LENGTH) {
            return Optional.of("10자 이상 64자 이하로 입력해 주세요.");
        }
        if (!ALLOWED.matcher(newPassword).matches()) {
            return Optional.of("영문·숫자·키보드 특수문자만 쓸 수 있습니다. 한글과 빈칸은 쓸 수 없습니다.");
        }
        if (newPassword.equals(loginId)) {
            return Optional.of("아이디와 다른 비밀번호를 입력해 주세요.");
        }
        return Optional.empty();
    }
}
