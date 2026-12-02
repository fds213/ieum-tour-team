package com.ieumtour.common.util;

/**
 * 검색어로 SQL {@code like} 무늬를 만든다. 검색어의 {@code %}·{@code _}는 글자 그대로 찾도록 막는다 —
 * 막지 않으면 "100%"로 찾았을 때 "100"이 들어간 모든 상품이 나온다.
 */
public final class Like {

    /** {@code like ... escape '\'}의 막는 글자 */
    public static final char ESCAPE = '\\';

    private Like() {}

    /** "100%" → "%100\%%" (이 글자가 들어간 것) */
    public static String contains(String keyword) {
        String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
