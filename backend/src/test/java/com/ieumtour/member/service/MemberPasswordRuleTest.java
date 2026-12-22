package com.ieumtour.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

class MemberPasswordRuleTest {

    private static final String EMAIL = "member@example.com";
    private static final String LENGTH = "8자 이상 32자 이하로 입력해 주세요.";
    private static final String CHARACTERS = "영문, 숫자, 특수문자만 쓸 수 있습니다. 한글은 쓸 수 없습니다.";
    private static final String COMMON = "널리 쓰이는 비밀번호입니다. 다른 비밀번호를 입력해 주세요.";

    @Test
    @DisplayName("7자는 거절하고 8자부터 받는다. 앞뒤 공백도 센다")
    void minimumLength() {
        assertThat(MemberPasswordRule.problem(null, EMAIL)).contains(LENGTH);
        assertThat(MemberPasswordRule.problem("", EMAIL)).contains(LENGTH);
        assertThat(MemberPasswordRule.problem("abcdefg", EMAIL)).contains(LENGTH);
        assertThat(MemberPasswordRule.problem("abcdefgz", EMAIL)).isEmpty();
        assertThat(MemberPasswordRule.problem(" abcdef ", EMAIL)).isEmpty();
    }

    @Test
    @DisplayName("32자는 받고 33자는 자르지 않고 거절한다")
    void maximumLength() {
        String limit = "a".repeat(31) + "b";
        assertThat(MemberPasswordRule.problem(limit, EMAIL)).isEmpty();
        assertThat(MemberPasswordRule.problem(limit + "c", EMAIL)).contains(LENGTH);
    }

    @ParameterizedTest(name = "{index}")
    @ValueSource(strings = {"비밀번호여덟글자", "abcdefgh가", "abcdefgh🌊", "\0abcdefgh", "abcd\0efgh", "abcdefgh\0", "abcdefgh\t"})
    @DisplayName("한글·이모지·NUL·탭이 하나라도 있으면 거절한다")
    void characters(String password) {
        assertThat(MemberPasswordRule.problem(password, EMAIL)).contains(CHARACTERS);
    }

    @Test
    @DisplayName("공백과 대소문자만 다른 이메일도 거절한다")
    void sameAsEmail() {
        assertThat(MemberPasswordRule.problem(" MeM ber@EXAMPLE.COM ", EMAIL))
                .contains("이메일과 다른 비밀번호를 입력해 주세요.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PassWord", "12345678", "qwerty123", "THISISMYPASSWORD", "010203040506070809"})
    @DisplayName("흔한 비밀번호는 대소문자를 바꿔도 거절한다")
    void commonPassword(String password) {
        assertThat(MemberPasswordRule.problem(password, EMAIL)).contains(COMMON);
    }

    @ParameterizedTest
    @ValueSource(strings = {"aaaaaaaaaaaaaaa", "passwordpassword", "123123123123123", "abcdabcd"})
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
    @DisplayName("길이가 맞지 않아도 허용하지 않는 문자를 먼저 알린다. 제어 문자와 일반 띄어쓰기 외의 공백도 거절한다")
    void charactersBeforeLength() {
        for (String password : List.of("한", "a".repeat(32) + "한", "abcdefgh\n", "abcdefgh\u007f", "abcdefgh\u00a0")) {
            assertThat(MemberPasswordRule.problem(password, EMAIL)).contains(CHARACTERS);
        }
    }

    @Test
    @DisplayName("가장 짧은 8자도 이메일과 같거나 한 글자로 채우면 거절한다")
    void shortestRejected() {
        assertThat(MemberPasswordRule.problem("A@bc.com", "a@bc.com")).contains("이메일과 다른 비밀번호를 입력해 주세요.");
        assertThat(MemberPasswordRule.problem("11111111", EMAIL)).contains(COMMON);
    }

    @Test
    @DisplayName("흔한 비밀번호 368개는 겹치지 않고 모두 8~32자이며 대문자로 바꿔도 거절한다")
    void commonPasswordList() throws IOException {
        List<String> values = new ClassPathResource("member/common-passwords.txt")
                .getContentAsString(StandardCharsets.UTF_8).lines().filter(line -> !line.startsWith("#")).toList();
        assertThat(values).hasSize(368).doesNotHaveDuplicates().allSatisfy(value -> {
            assertThat(value).hasSizeBetween(8, 32);
            assertThat(MemberPasswordRule.problem(value.toUpperCase(Locale.ROOT), EMAIL)).contains(COMMON);
        });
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
