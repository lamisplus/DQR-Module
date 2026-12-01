package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class AhdRefreshResponse extends AhdContextDto {
    // false when a refresh was already running for the facility
    private boolean started;
}
