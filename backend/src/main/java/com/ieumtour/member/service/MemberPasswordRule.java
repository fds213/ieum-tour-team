package com.ieumtour.member.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;

/** 자체 가입과 비밀번호 재설정에서 새 비밀번호를 검사한다(docs/api/member.md 3.6). */
final class MemberPasswordRule {

    private static final Set<String> COMMON_PASSWORDS = loadCommonPasswords();

    private MemberPasswordRule() {}

    /** 처음 어긴 규칙의 안내 문장을 돌려준다. 원문은 공백까지 그대로 두고 비교할 때만 바꾼다. */
    static Optional<String> problem(String password, String normalizedEmail) {
        if (password != null && password.chars().anyMatch(c -> c < 0x20 || c > 0x7E)) {
            return Optional.of("영문, 숫자, 특수문자, 띄어쓰기만 쓸 수 있습니다. 한글은 쓸 수 없습니다.");
        }
        if (password == null || password.length() < 15) {
            return Optional.of("15자 이상 입력해 주세요.");
        }
        if (password.length() > 72) {
            return Optional.of("72자 이하로 입력해 주세요.");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (lower.replaceAll("(?U)\\s+", "").equals(normalizedEmail)) {
            return Optional.of("이메일과 다른 비밀번호를 입력해 주세요.");
        }
        if (COMMON_PASSWORDS.contains(lower) || isRepeated(lower)) {
            return Optional.of("널리 쓰이는 비밀번호입니다. 다른 비밀번호를 입력해 주세요.");
        }
        return Optional.empty();
    }

    /** 같은 조각을 두 번 이상 이어 붙여 전체가 되는지 본다. */
    private static boolean isRepeated(String value) {
        int length = value.length();
        for (int size = 1; size <= length / 2; size++) {
            if (length % size == 0 && value.substring(0, size).repeat(length / size).equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** 출처와 사용 조건을 적은 주석을 건너뛰고 목록을 한 번만 읽는다. */
    private static Set<String> loadCommonPasswords() {
        ClassPathResource resource = new ClassPathResource("member/common-passwords.txt");
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            return reader.lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IOException e) {
            throw new UncheckedIOException("흔한 비밀번호 목록을 읽지 못했습니다.", e);
        }
    }
}
