package com.ieumtour.member.service;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** 자체 가입·로그인·비밀번호 찾기에서 같은 아이디를 찾는 기준(docs/api/member.md 3.6). */
final class MemberEmail {

    private static final Pattern VISIBLE_ASCII = Pattern.compile("[!-~]+");
    private static final Pattern ADDRESS = Pattern.compile("[^@.]+(?:\\.[^@.]+)*@[^@.]+(?:\\.[^@.]+)+");

    private MemberEmail() {}

    /** 앞뒤 공백만 지우고 주소가 맞으면 점과 + 뒤의 글자까지 그대로 소문자로 돌려준다. */
    static Optional<String> normalize(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String email = input.strip();
        // 켈빈 기호(K)는 소문자로 바꾸면 영문 k가 되므로 원래 글자를 먼저 확인한다.
        if (email.length() > 254
                || !VISIBLE_ASCII.matcher(email).matches()
                || !ADDRESS.matcher(email).matches()) {
            return Optional.empty();
        }
        return Optional.of(email.toLowerCase(Locale.ROOT));
    }
}
