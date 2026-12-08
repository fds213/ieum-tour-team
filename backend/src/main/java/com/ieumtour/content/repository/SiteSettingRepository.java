package com.ieumtour.content.repository;

import com.ieumtour.content.entity.SiteSetting;
import java.util.Collection;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface SiteSettingRepository extends Repository<SiteSetting, Long> {

    /** 요청한 키의 사이트 설정만 한 번에 읽는다. */
    List<SiteSetting> findBySettingKeyIn(Collection<String> settingKeys);
}
