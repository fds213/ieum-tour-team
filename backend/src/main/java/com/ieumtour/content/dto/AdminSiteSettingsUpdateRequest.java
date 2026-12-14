package com.ieumtour.content.dto;

import static com.ieumtour.common.exception.BusinessException.invalidField;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.net.IDN;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** 빠진 칸과 명시적인 null, 원 단위 정수와 문자열·소수를 구분하기 위해 JSON 타입 그대로 받는다. */
public record AdminSiteSettingsUpdateRequest(JsonNode body) {

    private static final List<String> FIELDS = List.of(
            "companyName", "ceoName", "businessNo", "tourismBusinessNo", "mailOrderBusinessNo",
            "guaranteeInsurance", "address", "phone", "email", "businessHours", "lunchHours",
            "logoUrl", "kakaoChannelUrl", "bankAccount", "relatedLinks", "snsLinks",
            "unpaidReleaseDays", "domesticFullPaymentLimitAmount", "version");
    private static final Map<String, String> BANK = Map.of(
            "bankName", "bank_name", "accountNo", "bank_account_no", "accountHolder", "bank_account_holder");
    private static final String TIME = "(?:[01][0-9]|2[0-3]):[0-5][0-9]";

    /** 요청 전체를 한 객체로 읽는다. */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public AdminSiteSettingsUpdateRequest {}

    /** 허용한 칸만 표의 키와 값으로 바꾼다. */
    public Map<String, String> validatedValues() {
        checkFields(body, FIELDS, "");
        var values = new LinkedHashMap<String, String>();
        for (String field : FIELDS) {
            JsonNode node = body.get(field);
            if (field.equals("bankAccount")) continue;
            String key = field.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
            values.put(key, switch (field) {
                case "unpaidReleaseDays" -> number(node, field, Integer.MAX_VALUE);
                case "version" -> number(node, field, Long.MAX_VALUE);
                case "domesticFullPaymentLimitAmount" -> node.isNull() ? null : number(node, field, 9_007_199_254_740_991L);
                case "relatedLinks", "snsLinks" -> links(node, field);
                case "logoUrl", "kakaoChannelUrl" -> node.isNull() ? null : url(node, field);
                default -> text(node, field, field.equals("companyName"));
            });
        }
        bankAccount(body.get("bankAccount"), values);
        String lunch = values.get("lunch_hours");
        if (!body.get("lunchHours").isNull() && (lunch == null || !lunch.matches(TIME + "~" + TIME))) {
            throw invalidField("lunchHours", "점심시간을 12:00~13:00 형식으로 입력해 주세요.");
        }
        return values;
    }

    /** 전체 수정에서 읽기 전용 칸을 보내거나 선택 칸을 누락할 수 없다. */
    private static void checkFields(JsonNode node, List<String> fields, String prefix) {
        if (!node.isObject()) throw invalidField(prefix, "객체로 보내 주세요.");
        for (String name : node.propertyNames()) {
            if (!fields.contains(name)) throw invalidField(prefix + name, "수정할 수 없는 칸입니다.");
        }
        for (String name : fields) {
            if (!node.has(name)) throw invalidField(prefix + name, "요청에 이 칸이 없습니다.");
        }
    }

    /** 선택 값의 공백은 비우고 필수 값은 공백만 넣을 수 없게 한다. */
    private static String text(JsonNode node, String field, boolean required) {
        if (node.isNull() && !required) return null;
        if (!node.isString() || node.stringValue().contains("\0")) throw invalidField(field, "문자로 입력해 주세요.");
        String value = node.stringValue().strip();
        if (required && value.isEmpty()) throw invalidField(field, "값을 입력해 주세요.");
        return value.isEmpty() ? null : value;
    }

    /** 금액은 브라우저에서 정확한 정수, 일수는 예약 날짜 계산에서 받는 int까지 허용한다. */
    private static String number(JsonNode node, String field, long max) {
        if (!node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() < 0 || node.longValue() > max) {
            throw invalidField(field, "0부터 " + max + "까지 정수로 입력해 주세요.");
        }
        return node.asString();
    }

    /** 계좌는 한 묶음으로 등록하거나 해제한다. */
    private static void bankAccount(JsonNode bank, Map<String, String> values) {
        if (!bank.isNull()) checkFields(bank, List.copyOf(BANK.keySet()), "bankAccount.");
        BANK.forEach((name, key) -> values.put(key,
                bank.isNull() ? null : text(bank.get(name), "bankAccount." + name, true)));
    }

    /** URL은 생략한 포트와 직접 쓴 -1을 구분하지 않으므로 원래 주소에서도 포트 형식을 확인한다. */
    private static String url(JsonNode node, String field) {
        String value = text(node, field, true);
        try {
            URI uri = URI.create(value);
            if ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) {
                var url = uri.toURL();
                if (url.getUserInfo() == null && !url.getHost().isBlank() && url.getPort() <= 65535
                        && (url.getHost().equals(url.getAuthority()) || url.getAuthority().matches(".*:[0-9]*"))
                        && (uri.getHost() != null || IDN.toASCII(url.getHost()).matches("[a-zA-Z0-9_.-]+"))) return value;
            }
        } catch (IllegalArgumentException | MalformedURLException ignored) {
            // 주소를 해석하지 못한 경우도 같은 안내를 보낸다.
        }
        throw invalidField(field, "계정 정보 없이 http:// 또는 https://로 시작하는 주소를 입력해 주세요. 포트 번호는 0부터 65535까지입니다.");
    }

    /** 각 항목의 이름 또는 SNS 코드와 주소를 확인하고 배열 순서대로 저장한다. */
    private static String links(JsonNode nodes, String field) {
        if (!nodes.isArray()) throw invalidField(field, "목록으로 보내 주세요.");
        boolean sns = field.equals("snsLinks");
        var result = JsonNodeFactory.instance.arrayNode();
        for (JsonNode item : nodes) {
            String prefix = field + "[" + result.size() + "].";
            checkFields(item, List.of(sns ? "type" : "name", "url"), prefix);
            var link = result.addObject();
            link.put("url", url(item.get("url"), prefix + "url"));
            if (sns) {
                try {
                    link.put("type", SiteSettings.SnsType.valueOf(item.get("type").asString("")).name());
                } catch (IllegalArgumentException e) {
                    throw invalidField(prefix + "type", "SNS 종류를 선택해 주세요.");
                }
            } else {
                link.put("name", text(item.get("name"), prefix + "name", true));
            }
        }
        return result.toString();
    }
}
