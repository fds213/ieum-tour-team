package com.ieumtour.product.repository;

import com.ieumtour.common.util.Like;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductCollection;
import com.ieumtour.product.entity.ProductCollectionItem;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/**
 * 상품 목록의 검색 조건. 받은 조건마다 SQL의 where 한 줄이 된다 — Legacy MyBatis의 {@code <if test>}와 같은 일이다.
 * 비운 조건(null·빈 목록)은 조건 없음이다(docs/api/README.md 3.5).
 */
public final class ProductSpecs {

    private ProductSpecs() {}

    /**
     * 고객 목록(C-02): 고객에게 보이는 상품(판매중·노출) 중에서.
     *
     * @param categoryIds 이 카테고리들 중 하나 (카테고리와 그 하위)
     * @param q 상품명·지역·상품코드에 들어간 글자(대소문자 무시). 앞뒤 빈칸을 지운 값
     * @param daysFrom 여행 일수 이상
     * @param daysTo 여행 일수 이하
     * @param productType 고객 메뉴의 상품 유형
     */
    public static Specification<Product> customerSearch(
            Collection<Long> categoryIds, String q, Integer daysFrom, Integer daysTo, ProductType productType) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("status"), ProductStatus.ON_SALE));
            where.add(cb.isTrue(root.get("visible")));
            if (categoryIds != null) {
                where.add(root.get("category").get("id").in(categoryIds));
            }
            if (q != null && !q.isEmpty()) {
                String pattern = Like.contains(q.toLowerCase());
                where.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, Like.ESCAPE),
                        cb.like(cb.lower(root.get("countryRegion")), pattern, Like.ESCAPE),
                        cb.like(cb.lower(root.get("productCode")), pattern, Like.ESCAPE)));
            }
            if (productType != null) {
                where.add(cb.equal(root.get("productType"), productType));
            }
            if (daysFrom != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("days"), daysFrom));
            }
            if (daysTo != null) {
                where.add(cb.lessThanOrEqualTo(root.get("days"), daysTo));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /** 노출한 묶음의 상품에 한해 찾고, 기획전 추천순이면 묶음 안 순서로 정렬한다. */
    public static Specification<Product> inVisibleCollection(long collectionId, boolean collectionOrder) {
        return (root, query, cb) -> {
            Join<Product, ProductCollectionItem> item = root.join("collectionItems");
            Join<ProductCollectionItem, ProductCollection> collection = item.join("collection");
            if (collectionOrder) {
                query.orderBy(cb.asc(item.get("displayOrder")), cb.asc(item.get("id")));
            }
            return cb.and(cb.equal(collection.get("id"), collectionId), cb.isTrue(collection.get("visible")));
        };
    }

    /**
     * 관리자 목록(A-10): 판매상태·노출과 상관없이 모든 상품 중에서.
     *
     * @param q 상품명·상품코드에 들어간 글자(대소문자 무시). 앞뒤 빈칸을 지운 값
     * @param categoryIds 이 카테고리들 중 하나 (카테고리와 그 하위)
     * @param statuses 이 판매상태들 중 하나
     * @param visible 노출 여부
     */
    public static Specification<Product> adminSearch(
            String q, Collection<Long> categoryIds, Collection<ProductStatus> statuses, Boolean visible) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (q != null && !q.isEmpty()) {
                String pattern = Like.contains(q.toLowerCase());
                where.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, Like.ESCAPE),
                        cb.like(cb.lower(root.get("productCode")), pattern, Like.ESCAPE)));
            }
            if (categoryIds != null) {
                where.add(root.get("category").get("id").in(categoryIds));
            }
            if (statuses != null && !statuses.isEmpty()) {
                where.add(root.get("status").in(statuses));
            }
            if (visible != null) {
                where.add(cb.equal(root.get("visible"), visible));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
