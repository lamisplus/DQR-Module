package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAction;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdFinding;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;

import java.util.List;

/** One clinical action or DQ finding with its client and full history, for the follow-up screen. */
@Data
public class AhdItemDetailDto {
    private String itemType;
    private AhdAction action;
    private AhdFinding finding;
    private String personUuid;
    private String patientId;
    private String hospitalNumber;
    private String criteriaLabel;
    private String ruleDescription;
    private boolean overdue;
    private List<AhdRows.HistoryRow> history;
}
