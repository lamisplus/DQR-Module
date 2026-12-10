package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;

/**
 * Worklist and report filters. itemType is ACTION or FINDING; status is OUTSTANDING, CLOSED or an
 * exact status; flag is overdue, unassigned, escalated or supervisor (the supervisor review list);
 * assignedTo accepts UNASSIGNED. from / to filter on the date identified.
 */
@Data
public class AhdItemFilter {
    private String itemType;
    private String status;
    private String assignedTo;
    private String ruleCode;
    private String criterion;
    private String search;
    private String personUuid;
    private String flag;
    private String from;
    private String to;
    private int page = 0;
    private int size = 10;
}
