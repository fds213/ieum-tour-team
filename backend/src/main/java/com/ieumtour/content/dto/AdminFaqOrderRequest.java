package com.ieumtour.content.dto;

import static com.ieumtour.common.exception.BusinessException.invalidField;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** 전체 FAQ의 새 순서와 화면이 조회했던 이전 차례. */
public record AdminFaqOrderRequest(List<Long> faqIds, List<Before> before) {

    public record Before(long id, String category) {}

    /** 표를 잠그기 전에 목록 형식, 중복 번호와 두 목록의 번호 일치를 검사한다. */
    public static AdminFaqOrderRequest read(JsonNode body) {
        JsonNode newOrder = nonEmptyList(body.path("faqIds"), "faqIds");
        JsonNode oldOrder = nonEmptyList(body.path("before"), "before");
        List<Long> faqIds = new ArrayList<>(newOrder.size());
        Set<Long> newIds = new HashSet<>();
        for (JsonNode item : newOrder) {
            long id = uniqueId(item, newIds, "faqIds");
            faqIds.add(id);
        }

        List<Before> before = new ArrayList<>(oldOrder.size());
        Set<Long> beforeIds = new HashSet<>();
        for (JsonNode item : oldOrder) {
            long id = uniqueId(item.path("id"), beforeIds, "before");
            JsonNode category = item.path("category");
            if (!category.isString() || category.stringValue().matches("(?U)\\s*")) {
                throw invalidField("before", "이전 순서에는 비어 있지 않은 분류 이름이 필요합니다.");
            }
            before.add(new Before(id, category.stringValue()));
        }
        if (!newIds.equals(beforeIds)) {
            throw invalidField("faqIds", "새 순서와 이전 순서에 같은 FAQ 번호가 들어 있어야 합니다.");
        }
        return new AdminFaqOrderRequest(List.copyOf(faqIds), List.copyOf(before));
    }

    /** 적어도 한 질문을 포함한 배열인지 확인한다. */
    private static JsonNode nonEmptyList(JsonNode node, String field) {
        if (!node.isArray() || node.isEmpty()) {
            throw invalidField(field, "FAQ가 한 건 이상 들어 있는 목록을 보내 주세요.");
        }
        return node;
    }

    /** 양의 정수인지 검사한 뒤 처음 나온 번호만 받는다. */
    private static long uniqueId(JsonNode node, Set<Long> seen, String field) {
        if (!node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() <= 0) {
            throw invalidField(field, "FAQ 번호는 양의 정수여야 합니다.");
        }
        long id = node.longValue();
        if (!seen.add(id)) {
            throw invalidField(field, "같은 FAQ 번호는 한 번만 보내 주세요.");
        }
        return id;
    }
}
