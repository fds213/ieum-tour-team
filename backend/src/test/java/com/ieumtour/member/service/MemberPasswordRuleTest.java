package com.ieumtour.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MemberPasswordRuleTest {

    private static final String EMAIL = "member@example.com";
    private static final String TOO_SHORT = "15자 이상 입력해 주세요.";
    private static final String TOO_LONG = "너무 깁니다. 영문은 72자, 한글은 24자까지 쓸 수 있습니다.";
    private static final String COMMON = "널리 쓰이는 비밀번호입니다. 다른 비밀번호를 입력해 주세요.";

    @Test
    @DisplayName("영문 14자는 거절하고 15자부터 받는다")
    void minimumLength() {
        assertThat(MemberPasswordRule.problem("abcdefghijklmn", EMAIL)).contains(TOO_SHORT);
        assertThat(MemberPasswordRule.problem("abcdefghijklmno", EMAIL)).isEmpty();
    }

    @Test
    @DisplayName("앞뒤 공백도 세고 이모지 한 개는 한 글자로 센다")
    void codePoints() {
        assertThat(MemberPasswordRule.problem(" abcdefghijklm ", EMAIL)).isEmpty();
        assertThat(MemberPasswordRule.problem("abcdefghijklm🌊", EMAIL)).contains(TOO_SHORT);
        assertThat(MemberPasswordRule.problem("abcdefghijklmn🌊", EMAIL)).isEmpty();
    }

    @Test
    @DisplayName("영문 72자는 받고 73자는 자르지 않고 거절한다")
    void byteLimit() {
        String limit = "a".repeat(71) + "b";
        assertThat(MemberPasswordRule.problem(limit, EMAIL)).isEmpty();
        assertThat(MemberPasswordRule.problem(limit + "c", EMAIL)).contains(TOO_LONG);
    }

    @Test
    @DisplayName("한글 24자는 72바이트다. 영문이나 한글을 한 글자 더 넣으면 거절한다")
    void koreanBytes() {
        String limit = "가".repeat(23) + "나";
        assertThat(MemberPasswordRule.problem(limit, EMAIL)).isEmpty();
        assertThat(MemberPasswordRule.problem(limit + "a", EMAIL)).contains(TOO_LONG);
        assertThat(MemberPasswordRule.problem(limit + "다", EMAIL)).contains(TOO_LONG);
    }

    @ParameterizedTest(name = "{index}")
    @ValueSource(strings = {"\0abcdefghijklmno", "abcdefgh\0abcdefgh", "abcdefghijklmno\0"})
    @DisplayName("길이가 맞아도 비밀번호의 처음·중간·끝에 NUL이 있으면 거절한다")
    void nulCharacter(String password) {
        assertThat(MemberPasswordRule.problem(password, EMAIL)).contains("비밀번호에 NUL 문자는 쓸 수 없습니다.");
    }

    @Test
    @DisplayName("공백과 대소문자만 다른 이메일도 거절한다")
    void sameAsEmail() {
        assertThat(MemberPasswordRule.problem(" MeM ber@EXAMPLE.COM ", EMAIL))
                .contains("이메일과 다른 비밀번호를 입력해 주세요.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"THISISMYPASSWORD", "010203040506070809", "zxcvbnmasdfghjkl"})
    @DisplayName("흔한 비밀번호는 대소문자를 바꿔도 거절한다")
    void commonPassword(String password) {
        assertThat(MemberPasswordRule.problem(password, EMAIL)).contains(COMMON);
    }

    @ParameterizedTest
    @ValueSource(strings = {"aaaaaaaaaaaaaaa", "passwordpassword", "123123123123123", "가🌊가🌊가🌊가🌊가🌊가🌊가🌊가🌊"})
    @DisplayName("한 글자나 같은 조각으로 전체를 채우면 거절한다")
    void repeated(String password) {
        assertThat(MemberPasswordRule.problem(password, EMAIL)).contains(COMMON);
    }

    @Test
    @DisplayName("일부만 되풀이하면 받는다")
    void partialRepeat() {
        assertThat(MemberPasswordRule.problem("passwordpassword!", EMAIL)).isEmpty();
    }

    @Test
    @DisplayName("이메일의 앞뒤 공백과 대문자를 정리하고 점과 + 뒤 글자는 살린다")
    void normalize() {
        assertThat(MemberEmail.normalize("  A.B+Trip@Example.COM  ")).contains("a.b+trip@example.com");
    }

    @Test
    @DisplayName("앞뒤 공백을 지운 이메일이 254자면 받고 255자면 거절한다")
    void emailLimit() {
        String address = "a".repeat(63) + "@" + ("b".repeat(62) + ".").repeat(3) + "c";
        assertThat(MemberEmail.normalize(" " + address + " ")).contains(address);
        assertThat(MemberEmail.normalize(address + "d")).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "\u212A@example.com", "한글@example.com", "a b@example.com", "ab.example.com", "a@@b.c",
        "a@b", "@b.c", "a@.c", "a@b.", "a\u0000@b.c"
    })
    @DisplayName("켈빈 기호와 한글, 주소 모양이 맞지 않는 이메일은 받지 않는다")
    void invalidEmail(String email) {
        assertThat(MemberEmail.normalize(email)).isEmpty();
    }
}
