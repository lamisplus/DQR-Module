package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdSetting;

import java.util.List;

/** The rule catalogue with versions and the configured thresholds (US-17). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AhdRulesDto {
    private List<Rule> rules;
    private List<AhdSetting> settings;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Rule {
        private String code;
        private int version;
        private String type;
        private String title;
        private String group;
        private boolean active;
        private String description;
    }
}
