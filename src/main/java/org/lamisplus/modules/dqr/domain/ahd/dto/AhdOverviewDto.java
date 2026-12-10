package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** The Overview Dashboard: three unique-client cards, five criterion cards and the classification split. */
@Data
@EqualsAndHashCode(callSuper = true)
public class AhdOverviewDto extends AhdContextDto {
    // null until the facility has been refreshed once, so the screen never shows a misleading 0
    private Cards cards;

    @Data
    public static class Cards {
        private Long ahdClients;
        private Long clientsWithFlags;
        private Long clientsWithActions;
        private final List<Criterion> criteria = new ArrayList<>();
        private Long ahdYes;
        private Long ahdNo;
        private Long ahdUnable;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Criterion {
        private String code;
        private String title;
        private String description;
        private Long count;
    }
}
