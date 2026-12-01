package org.lamisplus.modules.dqr.domain.ahd.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.lamisplus.modules.dqr.repository.ahd.AhdClientSummaryRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Summary cards and breakdowns for the AHD Monitoring and Follow-up Report and the worklist header. */
@Data
@EqualsAndHashCode(callSuper = true)
public class AhdReportDto extends AhdContextDto {
    private AhdClientSummaryRepository.ItemCounts counts;
    private List<AhdRows.NameCount> actionsByType;
    private List<AhdRows.NameCount> findingsByType;
    private Map<String, String> definitions;
    private LocalDateTime generatedAt;
}
