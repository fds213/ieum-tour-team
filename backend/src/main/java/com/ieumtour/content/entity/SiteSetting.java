package com.ieumtour.content.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 키와 값으로 저장하는 사이트 설정. */
@Entity
@Table(name = "site_setting")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SiteSetting extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "setting_key", nullable = false, length = 80)
    private String settingKey;

    @Column(name = "setting_value")
    private String settingValue;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 처음 저장하는 키의 작성자를 남긴다. */
    public SiteSetting(String key, Long adminId) {
        settingKey = key;
        createdBy = adminId;
    }

    /** 설정값과 수정자를 함께 바꾼다. */
    public void update(String value, Long adminId) {
        if (id != null && Objects.equals(settingValue, value)) return;
        settingValue = value;
        updatedBy = adminId;
    }
}
