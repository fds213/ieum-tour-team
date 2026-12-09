package com.ieumtour.content.repository;

import com.ieumtour.content.entity.SiteSetting;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface SiteSettingRepository extends Repository<SiteSetting, Long> {

    /** 요청한 키의 사이트 설정만 한 번에 읽는다. */
    List<SiteSetting> findBySettingKeyIn(Collection<String> settingKeys);

    /** 지정한 사이트 설정의 값만 읽는다. */
    @Query("select setting.settingValue from SiteSetting setting where setting.settingKey = :settingKey")
    Optional<String> findValueBySettingKey(@Param("settingKey") String settingKey);
}
