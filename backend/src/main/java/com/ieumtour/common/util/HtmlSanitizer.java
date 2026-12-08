package com.ieumtour.common.util;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

/**
 * 관리자가 리치텍스트 편집기로 쓴 HTML({@code …Html} 칸)에서 허용한 태그·속성만 남긴다. 고객 화면은 이 HTML을 받은 그대로
 * 그리므로({@code frontend/src/components/RichText.jsx}) 저장하기 전에 꼭 이것을 거친다 — 거르지 않으면 관리자 화면에 들어온
 * {@code <script>}나 {@code onerror}가 고객 브라우저에서 실행된다.
 *
 * <p>허용 목록(편집기 부품이 내보내는 태그와 맞춘다):
 * <ul>
 *   <li>글: {@code p}·{@code br}·{@code strong}·{@code b}·{@code em}·{@code i}·{@code u}·{@code s}·{@code h3}·{@code h4}
 *   <li>묶음: {@code ul}·{@code ol}(시작 번호 {@code start})·{@code li}·{@code blockquote}·{@code hr}
 *   <li>링크: {@code a}의 {@code href}만, 주소는 {@code http}·{@code https}·{@code mailto}만
 * </ul>
 * 그 밖의 태그({@code script}·{@code style}·{@code iframe} 등)는 지우고, 허용한 태그도 다른 속성({@code on…}·{@code style}·
 * {@code class} 등)은 지운다. {@code javascript:}·{@code data:} 주소와 상대 주소({@code /…}·{@code //…})의 {@code href}도 지우고,
 * 주소가 지워진 링크는 글자만 남긴다(눌리지 않는 링크 모양이 남지 않게).
 * {@code svg}·{@code math}는 안의 것까지 통째로 지운다 — 그 안의 {@code <a … />}는 닫는 태그 없이 남아, 고객 화면에서 뒤의 본문
 * 전체를 그 링크로 묶는다.
 * 그림({@code img})·표({@code table})는 편집기에서 넣을지 정하지 않아(docs/mvp-scope.md T7) 아직 넣지 않았다 — 정해지면 여기에 더한다.
 *
 * <p>사용: 영역의 Service가 저장하기 전에 {@code product.setDetailHtml(HtmlSanitizer.sanitize(request.detailHtml()))}처럼 부른다.
 */
public final class HtmlSanitizer {

    private static final Safelist SAFELIST = new Safelist()
            .addTags("p", "br", "strong", "b", "em", "i", "u", "s", "h3", "h4",
                    "ul", "ol", "li", "blockquote", "hr", "a")
            .addAttributes("a", "href")
            .addAttributes("ol", "start")
            .addProtocols("a", "href", "http", "https", "mailto");

    private HtmlSanitizer() {}

    /** 허용한 태그·속성만 남긴 HTML을 돌려준다. {@code null}이면 {@code null}이다. */
    public static String sanitize(String html) {
        if (html == null) {
            return null;
        }
        Document dirty = Jsoup.parseBodyFragment(html);
        dirty.select("svg, math").remove();
        Document clean = new Cleaner(SAFELIST).clean(dirty);
        clean.select("a:not([href])").unwrap();
        // 줄바꿈·들여쓰기를 더하지 않고 그대로 쓴다(편집기에 다시 불러와도 모양이 바뀌지 않게)
        clean.outputSettings().prettyPrint(false);
        return clean.body().html();
    }
}
