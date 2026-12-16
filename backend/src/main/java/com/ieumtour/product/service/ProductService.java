package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.service.NoticeService;
import com.ieumtour.product.dto.BookableSummary;
import com.ieumtour.product.dto.CategoryResponse;
import com.ieumtour.product.dto.DeparturePriceResponse;
import com.ieumtour.product.dto.MainResponse;
import com.ieumtour.product.dto.MainResponse.MainCollection;
import com.ieumtour.product.dto.MainResponse.MainNotice;
import com.ieumtour.product.dto.MainResponse.UpcomingDeparture;
import com.ieumtour.product.dto.ProductCollectionResponse;
import com.ieumtour.product.dto.ProductDeparture;
import com.ieumtour.product.dto.ProductDetail;
import com.ieumtour.product.dto.ProductImageResponse;
import com.ieumtour.product.dto.ProductItineraryResponse;
import com.ieumtour.product.dto.ProductListItem;
import com.ieumtour.product.dto.ProductSearchCondition;
import com.ieumtour.product.entity.Category;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductCollection;
import com.ieumtour.product.entity.ProductCollectionItem;
import com.ieumtour.product.entity.ProductImage;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.repository.CategoryRepository;
import com.ieumtour.product.repository.DeparturePriceRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductCollectionRepository;
import com.ieumtour.product.repository.ProductImageRepository;
import com.ieumtour.product.repository.ProductItineraryRepository;
import com.ieumtour.product.repository.ProductRepository;
import com.ieumtour.product.repository.ProductSpecs;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객 화면의 상품·카테고리 조회 (docs/api/product.md 2장). 읽기만 하므로 트랜잭션은 읽기 전용이다.
 *
 * <p>"오늘"·"지금"은 서버 시계(Clock, 한국 시간)에서 한 번 정해 모든 쿼리에 같은 값을 넘긴다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

    /** 추천순: 노출순서 → 최근 등록 → 번호 */
    private static final Sort RECOMMENDED_ORDER =
            Sort.by(Sort.Order.asc("displayOrder"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductCollectionRepository productCollectionRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductItineraryRepository productItineraryRepository;
    private final DepartureRepository departureRepository;
    private final DeparturePriceRepository departurePriceRepository;
    private final NoticeService noticeService;
    private final Clock clock;

    /** 메인(C-01). 묶음과 출발건에서 고른 상품만 모아 한 번씩 읽는다. */
    public MainResponse getMain() {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, KoreaTime.ZONE);
        Map<ProductCollection, List<Long>> groups = mainProductIds();
        Map<Long, DeparturePrice> first = firstDepartures(today, now);

        Map<Long, ProductListItem> cards = mainCards(groups, first.keySet(), today, now);

        List<MainCollection> collections = new ArrayList<>();
        groups.forEach((group, productIds) -> {
            List<ProductListItem> products = productIds.stream().filter(cards::containsKey).map(cards::get).toList();
            if (!products.isEmpty()) {
                collections.add(new MainCollection(group.getId(), group.getName(), products));
            }
        });
        List<UpcomingDeparture> upcoming = new ArrayList<>();
        first.forEach((id, price) -> {
            ProductListItem card = cards.get(id);
            if (card != null) {
                Departure d = price.getDeparture();
                upcoming.add(new UpcomingDeparture(d.getId(), id, card.name(), card.thumbnailUrl(),
                        card.nights(), card.days(), d.getDepartureDate(), d.getStartTime(),
                        d.getStatus(), d.remainingPax(), price.getPrice()));
            }
        });
        List<MainNotice> notices = noticeService.getNotices(PageRequest.of(0, 5)).stream()
                .map(n -> new MainNotice(n.id(), n.title(), n.pinned(), n.createdAt()))
                .toList();
        return new MainResponse(collections, upcoming, notices);
    }

    /** 묶음 카드에는 상품 목록과 같은 요약을 붙이고, 출발건에만 쓰일 상품은 요약 조회를 생략한다. */
    private Map<Long, ProductListItem> mainCards(
            Map<ProductCollection, List<Long>> groups, Set<Long> upcomingIds, LocalDate today, Instant now) {
        Set<Long> ids = new HashSet<>();
        groups.values().forEach(ids::addAll);
        Map<Long, BookableSummary> summaries = departureRepository.findBookableSummaryMap(ids, today, now);
        ids.addAll(upcomingIds);
        Map<Long, String> thumbnails = findThumbnailUrls(List.copyOf(ids));
        Map<Long, ProductListItem> cards = new HashMap<>();
        for (Product product : productRepository.findAllById(ids)) {
            // 연결을 읽은 뒤 판매를 중단하거나 숨긴 상품도 보내지 않는다.
            if (product.isVisible() && product.getStatus() == ProductStatus.ON_SALE) {
                long id = product.getId();
                cards.put(id, toListItem(product, summaries.get(id), thumbnails.get(id)));
            }
        }
        return cards;
    }

    /** 노출 순서를 유지하며 묶음마다 공개 상품 번호를 여덟 개까지 고른다. */
    private Map<ProductCollection, List<Long>> mainProductIds() {
        Map<ProductCollection, List<Long>> groups = new LinkedHashMap<>();
        for (ProductCollectionItem item : productCollectionRepository.findMainItems()) {
            List<Long> ids = groups.computeIfAbsent(item.getCollection(), key -> new ArrayList<>());
            if (ids.size() < 8) {
                ids.add(item.getProduct().getId());
            }
        }
        return groups;
    }

    /** 출발일과 시작 시각이 이른 순서로 상품마다 첫 출발건만 남긴다. */
    private Map<Long, DeparturePrice> firstDepartures(LocalDate today, Instant now) {
        Map<Long, DeparturePrice> first = new LinkedHashMap<>();
        for (DeparturePrice price : departureRepository.findUpcomingPrices(today, today.plusDays(30), now)) {
            first.putIfAbsent(price.getDeparture().getProduct().getId(), price);
            if (first.size() == 8) {
                break;
            }
        }
        return first;
    }

    /** 보이는 카테고리를 2단계 나무로 (C-50). */
    public List<CategoryResponse> getCategories() {
        List<Category> categories = categoryRepository.findVisible();
        Map<Long, List<CategoryResponse>> children = new HashMap<>();
        for (Category category : categories) {
            if (category.getParent() != null) {
                children.computeIfAbsent(category.getParent().getId(), id -> new ArrayList<>())
                        .add(new CategoryResponse(category.getId(), category.getName(), List.of()));
            }
        }
        return categories.stream()
                .filter(category -> category.getParent() == null)
                .map(category -> new CategoryResponse(
                        category.getId(), category.getName(), children.getOrDefault(category.getId(), List.of())))
                .toList();
    }

    /** 기획전 메뉴(C-50)에 쓸 노출 묶음의 번호와 이름을 읽는다. */
    public List<ProductCollectionResponse> getCollections() {
        return productCollectionRepository.findByVisibleTrueOrderByDisplayOrderAscIdAsc().stream()
                .map(collection -> new ProductCollectionResponse(collection.getId(), collection.getName()))
                .toList();
    }

    /**
     * 상품 목록·검색 (C-02). {@code month}·{@code departureStatus}를 보내면 최저가·다음 출발일·출발확정도 그 조건에 맞는
     * 출발건으로 계산하고, 그런 출발건이 없는 상품은 뺀다.
     *
     * <p>쪽 나누기를 DB가 아니라 여기서 한다: 최저가순·출발일순은 출발건에서 계산한 값으로 줄 세워야 해서 상품 표만으로는
     * 정렬할 수 없다. 보이는 상품은 많아야 수백 개 [가정]라 모두 읽어도 가볍다. 계속 늘어나는 목록(예약 등)은 이렇게 하지 말고
     * 관리자 상품 목록처럼 DB에서 쪽을 나눈다({@code Pageable}).
     */
    public Page<ProductListItem> getProducts(ProductSearchCondition condition, Pageable pageable) {
        DepartureStatus departureStatus = condition.departureStatus();
        if (departureStatus != null && departureStatus != DepartureStatus.GUARANTEED) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "출발 상태는 출발확정(GUARANTEED)만 고를 수 있습니다.");
        }
        ProductSort sort = ProductSort.from(pageable.getSort());
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);

        // 1. 조건에 맞는 보이는 상품을 추천순으로
        List<Long> categoryIds =
                condition.categoryId() == null ? null : categoryRepository.findIdsWithChildren(condition.categoryId());
        String q = condition.q() == null ? null : condition.q().strip();
        Specification<Product> search =
                ProductSpecs.customerSearch(categoryIds, q, condition.daysFrom(), condition.daysTo(), condition.productType());
        if (Boolean.TRUE.equals(condition.theme())) {
            search = search.and(ProductSpecs.customerSearch(null, "테마", null, null, null)
                    .or(ProductSpecs.customerSearch(null, "골프", null, null, null))
                    .or(ProductSpecs.customerSearch(null, "허니문", null, null, null)));
        }
        Long collectionId = condition.collectionId();
        boolean collectionOrder = collectionId != null && sort == ProductSort.RECOMMENDED;
        if (collectionId != null) {
            search = search.and(ProductSpecs.inVisibleCollection(collectionId, collectionOrder));
        }
        List<Product> products = productRepository.findAll(search, collectionOrder ? Sort.unsorted() : RECOMMENDED_ORDER);
        List<Long> productIds = products.stream().map(Product::getId).toList();

        // 2. 상품마다 예약할 수 있는 출발건 요약. 달·출발 상태를 고르면 그 출발건만으로 계산한다
        YearMonth month = condition.month() == null ? null : YearMonth.parse(condition.month());
        boolean soon = Boolean.TRUE.equals(condition.soon());
        LocalDate firstDay = month == null ? today : month.atDay(1);
        LocalDate lastDay = month == null ? DepartureRepository.NO_END : month.atEndOfMonth();
        LocalDate date = condition.date();
        if (date != null) {
            firstDay = date.isAfter(firstDay) ? date : firstDay;
            lastDay = date.isBefore(lastDay) ? date : lastDay;
        }
        LocalDate soonLimit = today.plusDays(30);
        if (soon && soonLimit.isBefore(lastDay)) {
            lastDay = soonLimit;
        }
        Map<Long, BookableSummary> summaries = departureRepository.findBookableSummaryMap(
                productIds,
                firstDay,
                lastDay,
                departureStatus == null
                        ? List.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED)
                        : List.of(departureStatus),
                today,
                now,
                condition.returnDate());
        Map<Long, String> thumbnails = findThumbnailUrls(productIds);

        // 3. 달·출발 상태를 골랐으면 그런 출발건이 없는 상품은 빼고, 고른 정렬로 줄 세운 뒤 한 쪽만 자른다
        boolean departureFiltered = date != null || condition.returnDate() != null || month != null || departureStatus != null || soon;
        List<ProductListItem> items = new ArrayList<>(products.stream()
                .filter(product -> !departureFiltered || summaries.containsKey(product.getId()))
                .map(product -> toListItem(product, summaries.get(product.getId()), thumbnails.get(product.getId())))
                .toList());
        sort.sort(items);

        int from = (int) Math.min(pageable.getOffset(), items.size());
        int to = Math.min(from + pageable.getPageSize(), items.size());
        return new PageImpl<>(items.subList(from, to), pageable, items.size());
    }

    /** 보이는 상품의 상세 (C-04). 없거나 보이지 않으면 404. */
    public ProductDetail getProduct(long id) {
        Product product = productRepository
                .findByIdAndStatusAndVisibleTrue(id, ProductStatus.ON_SALE)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND));
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);

        BookableSummary summary =
                departureRepository.findBookableSummaryMap(List.of(id), today, now).get(id);
        List<ProductImageResponse> images = productImageRepository.findForDetail(id).stream()
                .map(image -> new ProductImageResponse(image.getImageType(), image.getFileUrl(), image.getAltText()))
                .toList();
        List<ProductItineraryResponse> itineraries =
                productItineraryRepository.findByProductIdOrderByDayNo(id).stream()
                        .map(day -> new ProductItineraryResponse(
                                day.getDayNo(),
                                day.getTitle(),
                                day.getContentHtml(),
                                day.getHotel(),
                                day.getMealBreakfast(),
                                day.getMealLunch(),
                                day.getMealDinner()))
                        .toList();
        List<YearMonth> departureMonths = departureRepository.findBookableDates(id, today, now).stream()
                .map(YearMonth::from)
                .distinct()
                .toList();

        return new ProductDetail(
                product.getId(),
                product.getProductCode(),
                product.getName(),
                product.getSummary(),
                product.getCategory().getId(),
                product.getRegionType(),
                product.getCountryRegion(),
                product.getNights(),
                product.getDays(),
                summary == null ? null : summary.minPrice(),
                product.getDepositType(),
                product.getDepositAmount(),
                product.getDepositRate(),
                product.getBalanceDueDays(),
                product.getHighlightsHtml(),
                product.getDetailHtml(),
                product.getIncludedHtml(),
                product.getExcludedHtml(),
                product.getNoticeHtml(),
                product.getCancelPolicyHtml(),
                images,
                itineraries,
                departureMonths);
    }

    /**
     * 한 상품의 한 달 치 보이는 출발건 (C-04 출발일). 예약할 수 있는지와 남은 자리를 계산해 담는다.
     * 상품이 없거나 보이지 않으면 404.
     */
    public List<ProductDeparture> getDepartures(long productId, YearMonth month) {
        if (!productRepository.existsByIdAndStatusAndVisibleTrue(productId, ProductStatus.ON_SALE)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);

        List<Departure> departures =
                departureRepository.findVisible(productId, month.atDay(1), month.atEndOfMonth(), today);
        if (departures.isEmpty()) {
            return List.of();
        }
        List<Long> departureIds = departures.stream().map(Departure::getId).toList();
        Set<Long> bookableIds = new HashSet<>(departureRepository.findBookableIds(departureIds, today, now));
        Map<Long, List<DeparturePriceResponse>> prices = findPrices(departureIds);

        return departures.stream()
                .map(departure -> new ProductDeparture(
                        departure.getId(),
                        departure.getDepartureDate(),
                        departure.getReturnDate(),
                        departure.getStartTime(),
                        departure.getDeparturePlace(),
                        departure.getFlightInfo(),
                        departure.getStatus(),
                        departure.remainingPax(),
                        bookableIds.contains(departure.getId()),
                        KoreaTime.toApi(departure.getBookingDeadline()),
                        prices.getOrDefault(departure.getId(), List.of())))
                .toList();
    }

    /** 상품마다 목록에 보일 대표 이미지 주소. 상품이 없으면 쿼리를 부르지 않는다. */
    private Map<Long, String> findThumbnailUrls(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        // 노출순서대로 오므로 상품마다 처음 나온 것을 남긴다.
        return productImageRepository.findThumbnails(productIds).stream()
                .collect(Collectors.toMap(
                        image -> image.getProduct().getId(), ProductImage::getFileUrl, (first, later) -> first));
    }

    /** 출발건마다 연령별 가격, {@code ADULT}·{@code CHILD}·{@code INFANT} 순(enum에 적은 순서). */
    private Map<Long, List<DeparturePriceResponse>> findPrices(List<Long> departureIds) {
        return departurePriceRepository.findByDepartureIdIn(departureIds).stream()
                .sorted(Comparator.comparing(DeparturePrice::getAgeType))
                .collect(Collectors.groupingBy(
                        price -> price.getDeparture().getId(),
                        Collectors.mapping(
                                price -> new DeparturePriceResponse(
                                        price.getAgeType(), price.getPrice(), price.getAgeRuleText()),
                                Collectors.toList())));
    }

    /** 상품과 그 요약(없으면 {@code null})으로 목록 한 줄을 만든다. */
    private static ProductListItem toListItem(Product product, BookableSummary summary, String thumbnailUrl) {
        return new ProductListItem(
                product.getId(),
                product.getProductCode(),
                product.getName(),
                product.getSummary(),
                thumbnailUrl,
                product.getProductType(),
                product.getRegionType(),
                product.getCountryRegion(),
                product.getNights(),
                product.getDays(),
                summary == null ? null : summary.minPrice(),
                summary == null ? null : summary.nextDepartureDate(),
                summary != null && summary.guaranteed());
    }
}
