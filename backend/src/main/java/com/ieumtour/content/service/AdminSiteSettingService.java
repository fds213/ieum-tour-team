package com.ieumtour.content.service;

import static com.ieumtour.content.service.SiteSettingService.DOMESTIC_FULL_PAYMENT_LIMIT_AMOUNT;
import static com.ieumtour.content.service.SiteSettingService.UNPAID_RELEASE_DAYS;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.content.dto.AdminSiteSettingsResponse;
import com.ieumtour.content.dto.AdminSiteSettingsUpdateRequest;
import com.ieumtour.content.entity.SiteSetting;
import com.ieumtour.content.repository.SiteSettingRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminSiteSettingService {

    private final SiteSettingRepository repository;
    private final SiteSettingService settings;

    /** 공개 설정과 운영 설정을 같은 시점에 읽는다. 첫 등록 전에도 편집 화면을 열 수 있다. */
    @Transactional(readOnly = true)
    public AdminSiteSettingsResponse get() {
        var keys = new ArrayList<>(SiteSettingService.PUBLIC_KEYS);
        keys.addAll(List.of("version", UNPAID_RELEASE_DAYS, "infant_occupies_seat", DOMESTIC_FULL_PAYMENT_LIMIT_AMOUNT));
        var values = settings.readValues(keys);
        var site = settings.publicFields(values);
        var limit = SiteSettingService.paymentLimit(values.get(DOMESTIC_FULL_PAYMENT_LIMIT_AMOUNT));
        return new AdminSiteSettingsResponse(
                site.companyName(), site.ceoName(), site.businessNo(), site.tourismBusinessNo(),
                site.mailOrderBusinessNo(), site.guaranteeInsurance(), site.address(),
                site.phone(), site.email(), site.businessHours(), site.lunchHours(),
                site.logoUrl(), site.bankAccount(), site.kakaoChannelUrl(), site.relatedLinks(), site.snsLinks(),
                SiteSettingService.unpaidReleaseDays(values.get(UNPAID_RELEASE_DAYS)),
                Boolean.parseBoolean(values.getOrDefault("infant_occupies_seat", "true")),
                limit.isPresent() ? limit.getAsLong() : null, Long.parseLong(values.getOrDefault("version", "0")));
    }

    /** 잠금을 얻은 뒤 조회 당시 버전과 비교하고 설정과 버전을 한 번에 갱신한다. */
    @Transactional
    public AdminSiteSettingsResponse update(AdminSiteSettingsUpdateRequest request, Long adminId) {
        var changes = request.validatedValues();
        repository.lockForUpdate();
        var existing = repository.findBySettingKeyIn(changes.keySet()).stream()
                .collect(Collectors.toMap(SiteSetting::getSettingKey, Function.identity()));
        var version = existing.get("version");
        String current = version == null ? "0" : version.getSettingValue();
        if (!changes.get("version").equals(current)) throw new BusinessException(ContentErrorCode.SITE_SETTINGS_CHANGED);
        changes.put("version", Long.toString(Math.incrementExact(Long.parseLong(current))));
        changes.forEach((key, value) -> {
            var setting = existing.computeIfAbsent(key, name -> new SiteSetting(name, adminId));
            setting.update(value, adminId);
            if (setting.getId() == null) repository.save(setting);
        });
        return get();
    }
}
