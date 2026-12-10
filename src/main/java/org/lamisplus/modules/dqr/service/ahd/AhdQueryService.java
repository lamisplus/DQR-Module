package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.base.controller.apierror.EntityNotFoundException;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment;
import org.lamisplus.modules.dqr.domain.ahd.AhdRule;
import org.lamisplus.modules.dqr.domain.ahd.AhdSettings;
import org.lamisplus.modules.dqr.domain.ahd.AhdSource;
import org.lamisplus.modules.dqr.domain.ahd.dto.*;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAction;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdFinding;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdRefreshRun;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.lamisplus.modules.dqr.domain.cbs.projection.CbsSourceRows;
import org.lamisplus.modules.dqr.repository.ahd.AhdActionRepository;
import org.lamisplus.modules.dqr.repository.ahd.AhdClientSummaryRepository;
import org.lamisplus.modules.dqr.repository.ahd.AhdFindingRepository;
import org.lamisplus.modules.dqr.repository.ahd.AhdHistoryRepository;
import org.lamisplus.modules.dqr.repository.ahd.AhdRefreshRunRepository;
import org.lamisplus.modules.dqr.repository.cbs.CbsClinicalRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.lamisplus.modules.dqr.domain.ahd.AhdStatus.*;

/** Read side of the AHD screens. Every query is limited to the current user's facility. */
@Service
@RequiredArgsConstructor
public class AhdQueryService {

    // Sortable client list columns; no table alias (Spring Data adds it to native queries)
    private static final Map<String, String> CLIENT_SORTS = new HashMap<>();

    static {
        CLIENT_SORTS.put("patientId", "patient_id");
        CLIENT_SORTS.put("ageYears", "age_years");
        CLIENT_SORTS.put("openFlags", "open_flags");
        CLIENT_SORTS.put("openActions", "open_actions");
        CLIENT_SORTS.put("classification", "classification");
    }

    private static final Map<String, String> DEFINITIONS = new LinkedHashMap<>();

    static {
        DEFINITIONS.put("clientsWithOutstandingActions", "Distinct clients with at least one clinical action that is Pending, In Progress, Pending Verification or Escalated.");
        DEFINITIONS.put("assignedForReview", "Outstanding clinical actions and unresolved DQ findings that have a responsible reviewer.");
        DEFINITIONS.put("supervisorReview", "Outstanding items that are past their due date, unassigned for longer than the configured days, or escalated.");
        DEFINITIONS.put("outstandingActions", "Clinical action records not yet Completed, No Longer Applicable or Closed by Approved Exception. Requires Verification evaluations are not counted.");
        DEFINITIONS.put("unresolvedFindings", "DQ findings that are Open, Assigned, Under Review, Action Pending, Escalated or Pending Revalidation.");
        DEFINITIONS.put("completedActions", "Clinical actions closed because completion evidence was found in the source records or verified.");
        DEFINITIONS.put("resolvedFindings", "DQ findings closed after a successful revalidation (Revalidated - Passed).");
    }

    private final AhdAccess access;
    private final AhdRefreshService refreshService;
    private final AhdEngine engine;
    private final AhdSettingsService settings;
    private final AhdRefreshRunRepository runRepository;
    private final AhdClientSummaryRepository summaryRepository;
    private final AhdActionRepository actionRepository;
    private final AhdFindingRepository findingRepository;
    private final AhdHistoryRepository historyRepository;
    private final CbsClinicalRepository cbsClinical;
    private final AhdAuditService audit;

    // Context and refresh

    public AhdContextDto context() {
        AhdContextDto out = new AhdContextDto();
        fill(out, access.facilityId());
        return out;
    }

    public AhdRefreshResponse startRefresh() {
        Long facilityId = access.facilityId();
        AhdRefreshResponse out = new AhdRefreshResponse();
        out.setStarted(refreshService.requestRefresh(facilityId, access.userName()));
        fill(out, facilityId);
        return out;
    }

    public void fill(AhdContextDto out, Long facilityId) {
        AhdRefreshRun lastSuccess = runRepository.findFirstByFacilityIdAndStatusOrderByFinishedAtDesc(facilityId, "COMPLETED").orElse(null);
        AhdRefreshRun latest = runRepository.findFirstByFacilityIdOrderByStartedAtDesc(facilityId).orElse(null);
        out.setFacilityId(facilityId);
        out.setFacilityName(cbsClinical.facilityName(facilityId));
        out.setLastSuccessfulRefresh(lastSuccess);
        out.setLatestRun(latest);
        out.setProcessing(refreshService.isRunning(facilityId));
        out.setAsOfDate(lastSuccess == null ? null : lastSuccess.getAsOfDate());
        out.setStale(lastSuccess != null
                && ChronoUnit.HOURS.between(lastSuccess.getFinishedAt(), LocalDateTime.now()) > settings.current().getStaleHours());
        out.setLatestRunFailed(latest != null && "FAILED".equals(latest.getStatus()));
    }

    // Overview Dashboard

    public AhdOverviewDto overview(String from, String to) {
        validRange(from, to);
        Long facilityId = access.facilityId();
        AhdOverviewDto out = new AhdOverviewDto();
        fill(out, facilityId);
        if (out.getLastSuccessfulRefresh() == null) {
            return out;
        }
        AhdRows.OverviewCounts c = summaryRepository.overviewCounts(facilityId, blank(from), blank(to));
        AhdOverviewDto.Cards cards = new AhdOverviewDto.Cards();
        cards.setAhdClients(c.getAhdClients());
        cards.setClientsWithFlags(c.getClientsWithFlags());
        cards.setClientsWithActions(c.getClientsWithActions());
        cards.getCriteria().add(criterion(AhdRule.SEL_01, c.getRecentArt()));
        cards.getCriteria().add(criterion(AhdRule.SEL_02, c.getUnderFive()));
        cards.getCriteria().add(criterion(AhdRule.SEL_03, c.getUnsuppressed()));
        cards.getCriteria().add(criterion(AhdRule.SEL_04, c.getLowLevel()));
        cards.getCriteria().add(criterion(AhdRule.SEL_05, c.getRestarted()));
        cards.setAhdYes(c.getAhdYes());
        cards.setAhdNo(c.getAhdNo());
        cards.setAhdUnable(c.getAhdUnable());
        out.setCards(cards);
        return out;
    }

    private static AhdOverviewDto.Criterion criterion(AhdRule rule, Long count) {
        return new AhdOverviewDto.Criterion(rule.getCode(), rule.getTitle(), rule.getDescription(), count);
    }

    // AHD Client List (complete and criterion-specific)

    public AhdPage<AhdRows.ClientRow> clients(AhdClientFilter f) {
        validRange(f.getFrom(), f.getTo());
        String column = CLIENT_SORTS.getOrDefault(f.getSort(), "patient_id");
        Sort order = JpaSort.unsafe(direction(f.getDirection()), column).and(JpaSort.unsafe("person_uuid"));
        return new AhdPage<>(summaryRepository.clients(access.facilityId(), "all".equals(f.getScope()) ? "all" : "qualifying",
                like(f.getSearch()), blank(f.getCriterion()), blank(f.getClassification()), blank(f.getFlags()), blank(f.getActions()),
                blank(f.getFrom()), blank(f.getTo()), PageRequest.of(Math.max(f.getPage(), 0), size(f.getSize()), order)));
    }

    // Client AHD Alerts & Assessment (DQR View Alerts and the Patient Dashboard tab)

    public AhdClientDetailDto client(String personUuid) {
        Long facilityId = access.facilityId();
        AhdSource source = refreshService.loadClient(facilityId, personUuid);
        if (source == null) {
            throw new EntityNotFoundException(AhdClientDetailDto.class, "personUuid", personUuid);
        }
        AhdAssessment a = engine.assess(source, LocalDate.now(), settings.current());
        AhdClientDetailDto out = new AhdClientDetailDto();
        out.setPersonUuid(personUuid);
        out.setPatientId(source.getPatient().getPatientId());
        out.setHospitalNumber(source.getPatient().getHospitalNumber());
        out.setSex(source.getPatient().getSex());
        out.setDateOfBirth(source.getPatient().getDateOfBirth());
        out.setAgeYears(a.getAgeYears());
        out.setFacilityName(cbsClinical.facilityName(facilityId));
        out.setTreatmentStatus(a.getTreatmentStatus());
        out.setArtStartDate(a.getArtStartDate());
        out.setRestartDate(a.getRestartDate());
        out.setAssessedAt(LocalDateTime.now());
        runRepository.findFirstByFacilityIdAndStatusOrderByFinishedAtDesc(facilityId, "COMPLETED")
                .ifPresent(r -> out.setLastRefresh(r.getFinishedAt()));
        out.setAssessment(a);
        for (AhdAction action : actionRepository.findByFacilityIdAndPersonUuidOrderByFirstDetectedAtDesc(facilityId, personUuid)) {
            AhdClientDetailDto.Item<AhdAction> item = new AhdClientDetailDto.Item<>();
            item.setRecord(action);
            item.setHistory(historyRepository.historyFor(ITEM_ACTION, action.getId()));
            out.getActions().add(item);
        }
        for (AhdFinding finding : findingRepository.findByFacilityIdAndPersonUuidOrderByFirstDetectedAtDesc(facilityId, personUuid)) {
            AhdClientDetailDto.Item<AhdFinding> item = new AhdClientDetailDto.Item<>();
            item.setRecord(finding);
            item.setHistory(historyRepository.historyFor(ITEM_FINDING, finding.getId()));
            out.getFindings().add(item);
        }
        out.setOpenActions(out.getActions().stream().filter(i -> !ACTION_CLOSED.contains(i.getRecord().getStatus())).count());
        out.setOpenFindings(out.getFindings().stream().filter(i -> !DQ_CLOSED.contains(i.getRecord().getStatus())).count());
        if (!a.qualifies()) {
            out.setMonitoringStatus("Not in AHD monitoring");
        } else {
            out.setMonitoringStatus(out.getOpenActions() + out.getOpenFindings() > 0 ? "Requires Follow-up" : "Monitored");
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("qualifies", a.qualifies());
        audit.record(facilityId, "VIEW_CLIENT", personUuid, details, access.userName());
        return out;
    }

    // Monitoring & Follow-up worklists

    public AhdPage<AhdRows.ItemRow> items(AhdItemFilter f) {
        validRange(f.getFrom(), f.getTo());
        AhdSettings cfg = settings.current();
        return new AhdPage<>(summaryRepository.items(access.facilityId(), cfg.getUnassignedDays(), blank(f.getItemType()),
                blank(f.getStatus()), blank(f.getAssignedTo()), blank(f.getRuleCode()), blank(f.getCriterion()), like(f.getSearch()),
                blank(f.getPersonUuid()), blank(f.getFlag()), blank(f.getFrom()), blank(f.getTo()),
                PageRequest.of(Math.max(f.getPage(), 0), size(f.getSize()))));
    }

    public AhdItemDetailDto action(long id) {
        Long facilityId = access.facilityId();
        AhdAction action = actionRepository.findByIdAndFacilityId(id, facilityId)
                .orElseThrow(() -> new EntityNotFoundException(AhdAction.class, "id", String.valueOf(id)));
        AhdItemDetailDto out = header(ITEM_ACTION, facilityId, action.getPersonUuid(), action.getRuleCode(), id);
        out.setAction(action);
        out.setCriteriaLabel(action.getCriteriaLabel() != null ? action.getCriteriaLabel() : out.getCriteriaLabel());
        out.setOverdue(action.getDueDate() != null && action.getDueDate().isBefore(LocalDate.now()) && !ACTION_CLOSED.contains(action.getStatus()));
        return out;
    }

    public AhdItemDetailDto finding(long id) {
        Long facilityId = access.facilityId();
        AhdFinding finding = findingRepository.findByIdAndFacilityId(id, facilityId)
                .orElseThrow(() -> new EntityNotFoundException(AhdFinding.class, "id", String.valueOf(id)));
        AhdItemDetailDto out = header(ITEM_FINDING, facilityId, finding.getPersonUuid(), finding.getRuleCode(), id);
        out.setFinding(finding);
        out.setOverdue(finding.getDueDate() != null && finding.getDueDate().isBefore(LocalDate.now()) && !DQ_CLOSED.contains(finding.getStatus()));
        return out;
    }

    private AhdItemDetailDto header(String type, Long facilityId, String personUuid, String ruleCode, long id) {
        AhdItemDetailDto out = new AhdItemDetailDto();
        out.setItemType(type);
        out.setPersonUuid(personUuid);
        summaryRepository.findByFacilityIdAndPersonUuid(facilityId, personUuid).ifPresent(s -> {
            out.setPatientId(s.getPatientId());
            out.setHospitalNumber(s.getHospitalNumber());
            out.setCriteriaLabel(s.getCriteriaLabel());
        });
        AhdRule rule = AhdRule.byCode(ruleCode);
        out.setRuleDescription(rule == null ? null : rule.getDescription());
        out.setHistory(historyRepository.historyFor(type, id));
        return out;
    }

    public List<CbsSourceRows.User> assignableUsers() {
        return cbsClinical.assignableUsers(access.facilityId());
    }

    public List<String> assignees() {
        return summaryRepository.assignees(access.facilityId());
    }

    // Reports & Exports

    public AhdReportDto report(AhdItemFilter f) {
        validRange(f.getFrom(), f.getTo());
        Long facilityId = access.facilityId();
        int unassignedDays = settings.current().getUnassignedDays();
        AhdReportDto out = new AhdReportDto();
        fill(out, facilityId);
        // the cards count every status (outstanding, completed, resolved), so the status filter is left out
        // here; it applies to the exports and the worklists
        out.setCounts(summaryRepository.itemCounts(facilityId, unassignedDays, blank(f.getItemType()), null,
                blank(f.getAssignedTo()), blank(f.getRuleCode()), blank(f.getCriterion()), like(f.getSearch()), blank(f.getPersonUuid()),
                blank(f.getFlag()), blank(f.getFrom()), blank(f.getTo())));
        out.setActionsByType(summaryRepository.itemsByTitle(facilityId, unassignedDays, ITEM_ACTION, "OUTSTANDING",
                blank(f.getAssignedTo()), null, blank(f.getCriterion()), null, null, null, blank(f.getFrom()), blank(f.getTo())));
        out.setFindingsByType(summaryRepository.itemsByTitle(facilityId, unassignedDays, ITEM_FINDING, "OUTSTANDING",
                blank(f.getAssignedTo()), null, blank(f.getCriterion()), null, null, null, blank(f.getFrom()), blank(f.getTo())));
        out.setDefinitions(DEFINITIONS);
        out.setGeneratedAt(LocalDateTime.now());
        return out;
    }

    public AhdRulesDto rules() {
        List<AhdRulesDto.Rule> rules = Arrays.stream(AhdRule.values())
                .map(r -> new AhdRulesDto.Rule(r.getCode(), r.getVersion(), r.getType().name(), r.getTitle(), r.getGroup(), r.isActive(),
                        r.getDescription()))
                .collect(Collectors.toList());
        return new AhdRulesDto(rules, settings.all());
    }

    // helpers

    static void validRange(String from, String to) {
        LocalDate f = parse(from, "from");
        LocalDate t = parse(to, "to");
        if (f != null && t != null && t.isBefore(f)) {
            throw new IllegalArgumentException("The end date can't be earlier than the start date");
        }
    }

    private static LocalDate parse(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("The " + name + " date must be in yyyy-MM-dd format");
        }
    }

    static String blank(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    private static String like(String s) {
        String v = blank(s);
        return v == null ? null : "%" + v + "%";
    }

    private static int size(int size) {
        return size < 1 ? 10 : Math.min(size, 100000);
    }

    private static Sort.Direction direction(String d) {
        return "desc".equalsIgnoreCase(d) ? Sort.Direction.DESC : Sort.Direction.ASC;
    }
}
