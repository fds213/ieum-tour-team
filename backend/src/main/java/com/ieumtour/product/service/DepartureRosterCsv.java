package com.ieumtour.product.service;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Pattern;

/** A-25 명단 CSV. 엑셀에서 한글을 읽도록 UTF-8 BOM으로 시작한다. */
final class DepartureRosterCsv {

    private static final Pattern FORMULA = Pattern.compile("[\t\r\n]|\\s*[=+@＝＋－＠-]", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern QUOTE = Pattern.compile("[,\"\r\n]");
    private final StringBuilder text = new StringBuilder("\uFEFF");

    /** 빈 칸을 포함해 한 줄을 쓰고 CRLF로 끝낸다. */
    void addRow(Object... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) text.append(',');
            String value = Objects.toString(values[i], "");
            // 수식으로 읽힐 값은 작은따옴표부터 붙인다. 이 기호도 큰따옴표 안에 들어가야 한다.
            if (FORMULA.matcher(value).lookingAt()) value = "'" + value;
            if (QUOTE.matcher(value).find()) {
                text.append('"').append(value.replace("\"", "\"\"")).append('"');
            } else {
                text.append(value);
            }
        }
        text.append("\r\n");
    }

    /** 작성한 명단을 응답에 넣을 바이트로 바꾼다. */
    byte[] bytes() {
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
