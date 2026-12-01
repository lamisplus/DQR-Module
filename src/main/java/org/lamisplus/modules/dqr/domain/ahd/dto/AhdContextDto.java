package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdRefreshRun;

import java.time.LocalDate;

/** Facility and data-freshness header shown on every AHD screen. */
@Data
public class AhdContextDto {
    private Long facilityId;
    private String facilityName;
    private LocalDate asOfDate;
    private AhdRefreshRun lastSuccessfulRefresh;
    private AhdRefreshRun latestRun;
    private boolean processing;
    private boolean stale;
    private boolean latestRunFailed;
}
