package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;

/**
 * AHD Client List filters. criterion is SEL-01..SEL-05; flags and actions are "with" / "without";
 * scope "all" also lists clients who don't qualify but have a blocking DQ finding.
 * from / to filter on the date of the record that made the client qualify.
 */
@Data
public class AhdClientFilter {
    private String search;
    private String criterion;
    private String classification;
    private String flags;
    private String actions;
    private String scope;
    private String from;
    private String to;
    private int page = 0;
    private int size = 10;
    private String sort;
    private String direction;
}
