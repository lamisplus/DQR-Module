package org.lamisplus.modules.dqr.domain.ahd.entity;

import lombok.Data;

import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

@Data
@Entity
@Table(name = "ahd_setting")
public class AhdSetting {
    @Id
    private String settingKey;
    private String settingValue;
    private String description;
}
