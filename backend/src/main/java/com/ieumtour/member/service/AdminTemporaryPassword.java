package com.ieumtour.member.service;

import java.security.SecureRandom;

/**
 * 계정 추가·비밀번호 초기화(A-47) 때 서버가 만드는 임시 비밀번호 [가정](docs/api/member.md 1.4). 원문은 그 응답에 한 번만 보내고
 * 서버에는 BCrypt 해시만 남긴다 — 로그에 남기지 않는다.
 *
 * <ul>
 *   <li>12자. 영문 대소문자·숫자에서 헷갈리는 글자({@code 0}·{@code O}·{@code 1}·{@code l}·{@code I})를 뺀 57글자 가운데서 고른다
 *       — 화면 밖에서 직접 전하므로 옮겨 적다 틀리지 않게.
 *   <li>암호용 난수({@link SecureRandom})로 고른다. 경우의 수는 57의 12제곱(약 2의 70제곱)이다.
 * </ul>
 */
final class AdminTemporaryPassword {

    static final int LENGTH = 12;

    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private static final SecureRandom RANDOM = new SecureRandom();

    private AdminTemporaryPassword() {}

    /** 새 임시 비밀번호를 만든다. */
    static String generate() {
        StringBuilder password = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            password.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return password.toString();
    }
}
