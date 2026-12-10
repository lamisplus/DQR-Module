package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.dqr.domain.ahd.AhdRule;
import org.lamisplus.modules.dqr.domain.ahd.dto.AhdClientFilter;
import org.lamisplus.modules.dqr.domain.ahd.dto.AhdItemFilter;
import org.lamisplus.modules.dqr.domain.ahd.dto.AhdReportDto;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.lamisplus.modules.dqr.repository.ahd.AhdClientSummaryRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * CSV exports for Reports & Exports. Each file starts with the report title, facility, period,
 * filters, generation time and the rule versions (Table 11 "Authorized exports"). Every attempt is
 * written to ahd_audit_log. Exporting never changes an action or finding.
 */
@Service
@RequiredArgsConstructor
public class AhdExportService {

    private static final List<String> REPORTS = Arrays.asList("summary", "actions", "findings", "supervisor", "clients");
    private static final int MAX_ROWS = 100000;
    private static final Object SKIP = new Object();

    private final AhdAccess access;
    private final AhdQueryService queryService;
    private final AhdAuditService audit;

    public ResponseEntity<byte[]> export(String report, AhdItemFilter filter) {
        AhdQueryService.validRange(filter.getFrom(), filter.getTo());
        Long facilityId = access.facilityId();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("report", report);
        details.put("from", filter.getFrom());
        details.put("to", filter.getTo());
        details.put("status", filter.getStatus());
        details.put("criterion", filter.getCriterion());
        details.put("search", filter.getSearch());
        details.put("format", "CSV");
        if (!REPORTS.contains(report)) {
            details.put("outcome", "REJECTED");
            audit.record(facilityId, "EXPORT", report, details, access.userName());
            throw new IllegalArgumentException("Unknown report type: " + report);
        }
        try {
            String csv = build(report, filter, access.canViewClients());
            details.put("outcome", "SUCCESS");
            details.put("bytes", csv.length());
            audit.record(facilityId, "EXPORT", report, details, access.userName());
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ahd-" + report + "-" + LocalDate.now() + ".csv\"")
                    .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                    .body(csv.getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            details.put("outcome", "FAILED");
            details.put("error", e.getMessage());
            audit.record(facilityId, "EXPORT", report, details, access.userName());
            throw e;
        }
    }

    private String build(String report, AhdItemFilter filter, boolean ids) {
        AhdReportDto summary = queryService.report(filter);
        StringBuilder csv = new StringBuilder();
        line(csv, "Report", title(report));
        line(csv, "Facility", summary.getFacilityName());
        line(csv, "Reporting period", (filter.getFrom() == null ? "start" : filter.getFrom()) + " to "
                + (filter.getTo() == null ? "today" : filter.getTo()));
        line(csv, "Filters", "Status: " + or(filter.getStatus(), "All") + "; Criterion: " + or(filter.getCriterion(), "All")
                + "; Reviewer: " + or(filter.getAssignedTo(), "All")
                + (filter.getSearch() == null || filter.getSearch().trim().isEmpty() ? "" : "; Search: " + filter.getSearch()));
        line(csv, "Last successful refresh", summary.getLastSuccessfulRefresh() == null ? "Not available"
                : summary.getLastSuccessfulRefresh().getFinishedAt());
        line(csv, "Generated", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + " by " + access.userName());
        line(csv, "Rule versions", Arrays.stream(AhdRule.values()).filter(AhdRule::isActive)
                .map(r -> r.getCode() + " v" + r.getVersion()).collect(Collectors.joining("; ")));
        if (summary.isStale() || summary.isLatestRunFailed()) {
            line(csv, "Notice", "Data may be out of date: the last refresh is old or the latest refresh failed");
        }
        csv.append("\n");

        switch (report) {
            case "summary":
                summary(csv, summary);
                break;
            case "actions":
                items(csv, filter, "ACTION", null, ids);
                break;
            case "findings":
                items(csv, filter, "FINDING", null, ids);
                break;
            case "supervisor":
                items(csv, filter, null, "supervisor", ids);
                break;
            default:
                clients(csv, filter, ids);
        }
        return csv.toString();
    }

    private void summary(StringBuilder csv, AhdReportDto s) {
        AhdClientSummaryRepository.ItemCounts c = s.getCounts();
        Map<String, String> d = s.getDefinitions();
        line(csv, "Indicator", "Value", "Definition");
        line(csv, "Clients with outstanding actions", c.getClientsWithOutstandingActions(), d.get("clientsWithOutstandingActions"));
        line(csv, "Outstanding clinical actions", c.getOutstandingActions(), d.get("outstandingActions"));
        line(csv, "Completed clinical actions", c.getCompletedActions(), d.get("completedActions"));
        line(csv, "Unresolved DQ findings", c.getUnresolvedFindings(), d.get("unresolvedFindings"));
        line(csv, "Resolved DQ findings", c.getResolvedFindings(), d.get("resolvedFindings"));
        line(csv, "Cases assigned for review", c.getAssignedForReview(), d.get("assignedForReview"));
        line(csv, "Cases requiring supervisor review", c.getSupervisorReview(), d.get("supervisorReview"));
        csv.append("\n");
        line(csv, "Outstanding clinical action", "Count");
        s.getActionsByType().forEach(r -> line(csv, r.getName(), r.getCount()));
        csv.append("\n");
        line(csv, "Unresolved DQ finding (affected field)", "Count");
        s.getFindingsByType().forEach(r -> line(csv, r.getName(), r.getCount()));
    }

    private void items(StringBuilder csv, AhdItemFilter period, String type, String flag, boolean ids) {
        AhdItemFilter f = new AhdItemFilter();
        f.setItemType(type);
        f.setFlag(flag != null ? flag : period.getFlag());
        f.setStatus(period.getStatus());
        f.setAssignedTo(period.getAssignedTo());
        f.setCriterion(period.getCriterion());
        f.setRuleCode(period.getRuleCode());
        // the search box on Monitoring & Follow-up (Client ID / hospital number), so the file matches the list on screen
        f.setSearch(period.getSearch());
        f.setFrom(period.getFrom());
        f.setTo(period.getTo());
        f.setSize(MAX_ROWS);
        line(csv, "Item", onlyIf(ids, "Client ID"), "AHD criterion", "Rule", "Action / affected field", "Reason / finding",
                "Priority / severity", "Date identified", "Due date", "Responsible reviewer", "Status", "Escalation",
                "Overdue", "Last follow-up", "Last revalidation");
        for (AhdRows.ItemRow r : queryService.items(f).getContent()) {
            line(csv, ("ACTION".equals(r.getItemType()) ? "CA-" : "DQ-") + r.getId(), onlyIf(ids, r.getPatientId()), r.getCriteriaLabel(),
                    r.getRuleCode(), r.getTitle(), r.getDetail(), r.getPriority(), r.getDateIdentified(), r.getDueDate(),
                    or(r.getAssignedTo(), "Unassigned"), r.getStatus(), r.getEscalationLevel(), r.getOverdue(), r.getLastFollowUp(),
                    r.getLastRevalidation());
        }
    }

    private void clients(StringBuilder csv, AhdItemFilter period, boolean ids) {
        AhdClientFilter f = new AhdClientFilter();
        f.setCriterion(period.getCriterion());
        f.setFrom(period.getFrom());
        f.setTo(period.getTo());
        f.setSize(MAX_ROWS);
        line(csv, onlyIf(ids, "Client ID"), "Sex", "Age", "Treatment status", "AHD criteria", "AHD classification",
                "Criterion date", "DQ flags", "Outstanding clinical actions");
        for (AhdRows.ClientRow r : queryService.clients(f).getContent()) {
            line(csv, onlyIf(ids, r.getPatientId()), r.getSex(), r.getAgeYears(), r.getTreatmentStatus(), r.getCriteriaLabel(),
                    r.getClassification(), r.getCriterionDate(), r.getOpenFlags(), r.getOpenActions());
        }
    }

    private static String title(String report) {
        switch (report) {
            case "summary":
                return "AHD Monitoring and Follow-up Summary";
            case "actions":
                return "Outstanding AHD Clinical Actions";
            case "findings":
                return "AHD Data Quality Report";
            case "supervisor":
                return "AHD Escalation Review";
            default:
                return "AHD Client List";
        }
    }

    private static String or(String v, String fallback) {
        return v == null || v.trim().isEmpty() ? fallback : v;
    }

    private static void line(StringBuilder csv, Object... values) {
        boolean first = true;
        for (Object value : values) {
            if (value == SKIP) {
                continue;
            }
            if (!first) {
                csv.append(',');
            }
            csv.append(escape(value));
            first = false;
        }
        csv.append('\n');
    }

    private static Object onlyIf(boolean include, Object value) {
        return include ? value : SKIP;
    }

    private static String escape(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v);
        // Leading = + - @ would make Excel treat the cell as a formula
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
