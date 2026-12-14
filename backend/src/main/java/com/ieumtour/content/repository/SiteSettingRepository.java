package com.ieumtour.content.repository;

import com.ieumtour.content.entity.SiteSetting;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface SiteSettingRepository extends Repository<SiteSetting, Long> {

    /** 첫 저장은 잠글 행이 없다. 조회는 허용하고 설정을 쓰는 요청만 한 번에 하나씩 처리한다. */
    @Modifying
    @Query(value = "lock table site_setting in share row exclusive mode", nativeQuery = true)
    void lockForUpdate();

    /** 행이 없던 설정을 추가한다. */
    SiteSetting save(SiteSetting setting);

    /** 요청한 키의 사이트 설정만 한 번에 읽는다. */
    List<SiteSetting> findBySettingKeyIn(Collection<String> settingKeys);

    /** 지정한 사이트 설정의 값만 읽는다. */
    @Query("select setting.settingValue from SiteSetting setting where setting.settingKey = :settingKey")
    Optional<String> findValueBySettingKey(@Param("settingKey") String settingKey);
}
