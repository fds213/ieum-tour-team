package com.ieumtour.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.common.util.HtmlSanitizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HtmlSanitizerTest {

    @Test
    @DisplayName("편집기가 쓰는 태그와 한글은 그대로 남는다")
    void keepsAllowedTags() {
        String html = "<h3>제주 3일</h3><p><strong>굵게</strong> <em>기울임</em> <u>밑줄</u> <s>취소</s><br>둘째 줄</p>"
                + "<ul><li>왕복 항공</li></ul><ol><li>첫째</li></ol><blockquote><p>인용</p></blockquote><hr>"
                + "<h4>작은 제목</h4><p><b>b</b><i>i</i></p>";

        assertThat(HtmlSanitizer.sanitize(html)).isEqualTo(html);
    }

    @Test
    @DisplayName("<script>는 안의 글까지 지운다")
    void removesScript() {
        assertThat(HtmlSanitizer.sanitize("<p>안내</p><script>alert(1)</script>")).isEqualTo("<p>안내</p>");
    }

    @Test
    @DisplayName("onerror 같은 on… 속성과 허용하지 않은 img는 지운다")
    void removesEventHandler() {
        assertThat(HtmlSanitizer.sanitize("<p onclick=\"alert(1)\">안내<img src=x onerror=\"alert(1)\"></p>"))
                .isEqualTo("<p>안내</p>");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "javascript:alert(1)",
            "JavaScript:alert(1)",
            " javascript:alert(1)",
            "java&#x09;script:alert(1)",
            "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==",
            "/admin",
            "//evil.example",
            "vbscript:msgbox(1)"
    })
    @DisplayName("javascript:·data:·상대 주소 링크는 href를 지운다")
    void removesUnsafeHref(String href) {
        assertThat(HtmlSanitizer.sanitize("<a href=\"" + href + "\">링크</a>")).isEqualTo("링크");
    }

    @Test
    @DisplayName("http·https·mailto 링크는 남기고 다른 속성은 지운다")
    void keepsSafeHref() {
        String html = "<a href=\"https://example.com/a?b=1&amp;c=2\" target=\"_blank\" style=\"color:red\" onclick=\"alert(1)\">가</a>"
                + "<a href=\"http://example.com\">나</a><a href=\"mailto:help@example.com\">다</a>";

        assertThat(HtmlSanitizer.sanitize(html)).isEqualTo(
                "<a href=\"https://example.com/a?b=1&amp;c=2\">가</a>"
                        + "<a href=\"http://example.com\">나</a><a href=\"mailto:help@example.com\">다</a>");
    }

    @Test
    @DisplayName("style·iframe·form 같은 태그와 style·class 속성은 지운다")
    void removesOtherTagsAndAttributes() {
        String html = "<style>p{display:none}</style><iframe src=\"https://example.com\"></iframe>"
                + "<form action=\"https://example.com\"><input name=\"q\"></form>"
                + "<p style=\"color:red\" class=\"x\">본문</p><!-- 메모 -->";

        assertThat(HtmlSanitizer.sanitize(html)).isEqualTo("<p>본문</p>");
    }

    @Test
    @DisplayName("태그를 닫지 않거나 꺾쇠를 글자로 쓴 글도 HTML로 실행되지 않게 바꾼다")
    void escapesBrokenMarkup() {
        assertThat(HtmlSanitizer.sanitize("<p>1 < 2 & 3 > 2")).isEqualTo("<p>1 &lt; 2 &amp; 3 &gt; 2</p>");
        assertThat(HtmlSanitizer.sanitize("<scr<script>ipt>alert(1)</script>")).isEqualTo("ipt&gt;alert(1)");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<svg><a href=\"https://evil.example\" /></svg><p>본문</p>",
            "<math><a href=\"https://evil.example\" /></math><p>본문</p>",
            "<svg><a xlink:href=\"javascript:alert(1)\">x</a></svg><p>본문</p>"
    })
    @DisplayName("svg·math 안의 링크는 통째로 지워, 뒤 본문이 링크로 묶이지 않는다")
    void removesForeignContent(String html) {
        assertThat(HtmlSanitizer.sanitize(html)).isEqualTo("<p>본문</p>");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<svg><a href=\"https://evil.example\" /></svg><p>본문</p>",
            "<p>1 < 2 & 3 > 2",
            "<ul><li><p>항목</p><ul><li><p>하위</p></li></ul></li></ul><p></p><p>앞&nbsp;&nbsp;뒤</p>",
            "<a href=\"tel:031-000-0000\">전화</a><a href=\"https://example.com/제주?q=한글&amp;p=1\">링크</a>"
    })
    @DisplayName("거른 HTML을 한 번 더 걸러도 같다")
    void idempotent(String html) {
        String once = HtmlSanitizer.sanitize(html);
        assertThat(HtmlSanitizer.sanitize(once)).isEqualTo(once);
    }

    @Test
    @DisplayName("편집기가 내보내는 모양(목록 안 문단·빈 문단·시작 번호·nbsp·한글 주소)은 그대로 남는다")
    void keepsEditorOutput() {
        String html = "<ol start=\"3\"><li><p>셋째</p></li></ol><ul><li><p>항목</p><ul><li><p>하위</p></li></ul></li></ul>"
                + "<p></p><p><br></p><p>앞&nbsp;&nbsp;뒤</p><p><a href=\"https://example.com/제주?q=한글&amp;p=1\">링크</a></p>";

        assertThat(HtmlSanitizer.sanitize(html)).isEqualTo(html);
    }

    @Test
    @DisplayName("주소를 지운 링크는 링크 모양 없이 글자만 남긴다")
    void unwrapsLinkWithoutHref() {
        assertThat(HtmlSanitizer.sanitize("<p><a href=\"tel:031-000-0000\">전화 상담</a> <a href=\"//evil.example\">x</a></p>"))
                .isEqualTo("<p>전화 상담 x</p>");
    }

    @Test
    @DisplayName("null은 null, 빈 글은 빈 글이다")
    void keepsNullAndEmpty() {
        assertThat(HtmlSanitizer.sanitize(null)).isNull();
        assertThat(HtmlSanitizer.sanitize("")).isEmpty();
    }
}
