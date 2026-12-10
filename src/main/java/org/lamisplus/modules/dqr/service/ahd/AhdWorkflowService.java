package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.base.controller.apierror.EntityNotFoundException;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment;
import org.lamisplus.modules.dqr.domain.ahd.dto.AhdItemDetailDto;
import org.lamisplus.modules.dqr.domain.ahd.dto.AhdRequests;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdAction;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdFinding;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdHistory;
import org.lamisplus.modules.dqr.repository.ahd.AhdActionRepository;
import org.lamisplus.modules.dqr.repository.ahd.AhdFindingRepository;
import org.lamisplus.modules.dqr.repository.ahd.AhdHistoryRepository;
import org.lamisplus.modules.dqr.repository.cbs.CbsClinicalRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.lamisplus.modules.dqr.domain.ahd.AhdStatus.*;

/**
 * Follow-up workflow for clinical actions and DQ findings (Tables 10 and 11, Figures 6B and 7A).
 *
 * Clinical action: Pending -> In Progress -> Pending Verification -> Completed, with Escalated at any
 * open step. "Verify" re-runs the rules for the client: the action is Completed only when the
 * rule-specific completion evidence is in the source records (FR-CA-07, AC-12-03). Opening an action
 * never changes its status.
 *
 * DQ finding: Open -> Assigned -> Under Review -> Action Pending / Pending Revalidation -> Resolved,
 * with Escalated at any open step. Resolved only after a passed revalidation (AC-10-02).
 *
 * Both can be closed by an approved exception, which needs the approve permission and a reason.
 * Nothing here edits clinical records. Disallowed steps throw IllegalArgumentException, which
 * Core turns into a 400 with the message shown to the user.
 */
@Service
@RequiredArgsConstructor
public class AhdWorkflowService {

    private final AhdAccess access;
    private final AhdActionRepository actionRepository;
    private final AhdFindingRepository findingRepository;
    private final AhdHistoryRepository historyRepository;
    private final CbsClinicalRepository cbsClinical;
    private final AhdRefreshService refreshService;
    private final AhdQueryService queryService;
    private final AhdStore store;

    // Clinical actions

    public AhdItemDetailDto assignAction(long id, AhdRequests.Assign request) {
        AhdAction a = openAction(id);
        String assignee = assignee(a.getFacilityId(), request.getAssignedTo());
        String previous = a.getAssignedTo();
        a.setAssignedTo(assignee);
        a.setAssignedAt(LocalDateTime.now());
        save(a);
        history(ITEM_ACTION, a.getId(), previous == null ? "ASSIGNED" : "REASSIGNED", a.getStatus(), a.getStatus(),
                "Assigned to " + assignee, null, details("previousAssignee", previous, "newAssignee", assignee));
        return queryService.action(id);
    }

    /** Records a follow-up; completed = true sends the action for verification (Pending Verification). */
    public AhdItemDetailDto followUpAction(long id, AhdRequests.FollowUp request) {
        AhdAction a = openAction(id);
        String from = a.getStatus();
        if (request.isCompleted() && blank(request.getEvidenceReference())) {
            throw new IllegalArgumentException("Enter the completion evidence (for example the clinic visit or result) before marking it done");
        }
        String to = request.isCompleted() ? ACTION_PENDING_VERIFICATION : (ACTION_PENDING.equals(from) ? ACTION_IN_PROGRESS : from);
        a.setStatus(to);
        a.setNextFollowUp(request.getNextFollowUp());
        save(a);
        history(ITEM_ACTION, a.getId(), request.isCompleted() ? "COMPLETION_RECORDED" : "FOLLOW_UP", from, to, request.getNote().trim(),
                request.getActionDate(), details("evidenceReference", trim(request.getEvidenceReference()),
                        "nextFollowUp", request.getNextFollowUp() == null ? null : request.getNextFollowUp().toString()));
        store.updateCounts(a.getFacilityId(), a.getPersonUuid());
        return queryService.action(id);
    }

    /** Re-runs the rules: Completed only if the source records now show this action is no longer outstanding. */
    public AhdItemDetailDto verifyAction(long id) {
        AhdAction a = openAction(id);
        String from = a.getStatus();
        AhdAssessment now = refreshService.assessClient(a.getFacilityId(), a.getPersonUuid());
        AhdAssessment.ActionResult same = now == null ? null : now.getActions().stream()
                .filter(r -> a.getDedupKey().equals(r.getDedupKey())).findFirst().orElse(null);
        Map<String, Object> d = details("ruleCode", a.getRuleCode(), "ruleVersion", a.getRuleVersion(), "verifiedOn", LocalDate.now().toString());
        if (same != null && COMPLETED.equals(same.getOutcome())) {
            a.setStatus(ACTION_COMPLETED);
            a.setActive(false);
            a.setClosedAt(LocalDateTime.now());
            a.setClearedAt(LocalDateTime.now());
            save(a);
            d.put("outcome", "VERIFIED");
            history(ITEM_ACTION, a.getId(), "VERIFIED", from, ACTION_COMPLETED, "Completion verified in the source records: " + same.getReason(), null, d);
        } else {
            d.put("outcome", "NOT_VERIFIED");
            String why = same == null ? (now == null ? "the client's records could not be read" : "the rule no longer evaluates this action")
                    : same.getReason();
            history(ITEM_ACTION, a.getId(), "VERIFICATION_FAILED", from, from, "Completion evidence not found yet: " + why
                    + ". Record it in the source module, or close by approved exception.", null, d);
        }
        store.updateCounts(a.getFacilityId(), a.getPersonUuid());
        return queryService.action(id);
    }

    public AhdItemDetailDto escalateAction(long id, AhdRequests.Escalate request) {
        AhdAction a = openAction(id);
        String from = a.getStatus();
        a.setStatus(ACTION_ESCALATED);
        a.setEscalationLevel(request.getLevel().trim());
        save(a);
        history(ITEM_ACTION, a.getId(), "ESCALATED", from, ACTION_ESCALATED, request.getNote().trim(), LocalDate.now(),
                details("level", request.getLevel().trim(), "recipient", trim(request.getRecipient())));
        return queryService.action(id);
    }

    public AhdItemDetailDto closeActionByException(long id, AhdRequests.Note request) {
        AhdAction a = openAction(id);
        String from = a.getStatus();
        a.setStatus(ACTION_CLOSED_EXCEPTION);
        a.setActive(false);
        a.setClosedAt(LocalDateTime.now());
        save(a);
        history(ITEM_ACTION, a.getId(), "CLOSED_BY_EXCEPTION", from, ACTION_CLOSED_EXCEPTION, request.getNote().trim(), null,
                details("approver", access.userName()));
        store.updateCounts(a.getFacilityId(), a.getPersonUuid());
        return queryService.action(id);
    }

    // DQ findings

    public AhdItemDetailDto assignFinding(long id, AhdRequests.Assign request) {
        AhdFinding f = openFinding(id);
        String assignee = assignee(f.getFacilityId(), request.getAssignedTo());
        String previous = f.getAssignedTo();
        String from = f.getStatus();
        f.setAssignedTo(assignee);
        f.setAssignedAt(LocalDateTime.now());
        if (DQ_OPEN.equals(from)) {
            f.setStatus(DQ_ASSIGNED);
        }
        save(f);
        history(ITEM_FINDING, f.getId(), previous == null ? "ASSIGNED" : "REASSIGNED", from, f.getStatus(), "Assigned to " + assignee, null,
                details("previousAssignee", previous, "newAssignee", assignee));
        return queryService.finding(id);
    }

    public AhdItemDetailDto startFindingReview(long id) {
        AhdFinding f = openFinding(id);
        String from = f.getStatus();
        List<String> allowed = Arrays.asList(DQ_OPEN, DQ_ASSIGNED, DQ_ESCALATED, DQ_ACTION_PENDING);
        if (!allowed.contains(from)) {
            throw new IllegalArgumentException("Review has already started for this finding");
        }
        f.setStatus(DQ_UNDER_REVIEW);
        save(f);
        history(ITEM_FINDING, f.getId(), "REVIEW_STARTED", from, DQ_UNDER_REVIEW, null, null, null);
        return queryService.finding(id);
    }

    /** Records the correction or clarification; completed = true asks for revalidation, false leaves it Action Pending. */
    public AhdItemDetailDto recordCorrection(long id, AhdRequests.FollowUp request) {
        AhdFinding f = openFinding(id);
        String from = f.getStatus();
        String to = request.isCompleted() ? DQ_PENDING_REVALIDATION : DQ_ACTION_PENDING;
        f.setStatus(to);
        save(f);
        history(ITEM_FINDING, f.getId(), request.isCompleted() ? "CORRECTION_RECORDED" : "CLARIFICATION_RECORDED", from, to,
                request.getNote().trim(), request.getActionDate(), details("sourceReference", trim(request.getEvidenceReference())));
        return queryService.finding(id);
    }

    /** Re-reads the client's records and runs the rules again (US-10). */
    public AhdItemDetailDto revalidate(long id) {
        AhdFinding f = openFinding(id);
        String from = f.getStatus();
        AhdAssessment now = refreshService.assessClient(f.getFacilityId(), f.getPersonUuid());
        Map<String, Object> d = details("ruleCode", f.getRuleCode(), "ruleVersion", f.getRuleVersion(),
                "previousOutcome", f.getLastRevalidation(), "revalidatedOn", LocalDate.now().toString());
        f.setLastRevalidatedAt(LocalDateTime.now());
        if (now == null) {
            d.put("outcome", "UNABLE_TO_ASSESS");
            save(f);
            history(ITEM_FINDING, f.getId(), "REVALIDATED", from, from, "Unable to assess: the client's records could not be read for this facility", null, d);
            return queryService.finding(id);
        }
        AhdAssessment.FindingResult still = now.getFindings().stream()
                .filter(x -> f.getDedupKey().equals(x.getDedupKey())).findFirst().orElse(null);
        if (still != null) {
            f.setLastRevalidation("FAILED");
            f.setDescription(still.getDescription());
            if (DQ_PENDING_REVALIDATION.equals(from)) {
                f.setStatus(DQ_UNDER_REVIEW);
            }
            save(f);
            d.put("outcome", "FAILED");
            history(ITEM_FINDING, f.getId(), "REVALIDATED", from, f.getStatus(), "Revalidated - Still Failing: " + still.getDescription(), null, d);
        } else {
            f.setLastRevalidation("PASSED");
            f.setStatus(DQ_RESOLVED);
            f.setActive(false);
            f.setClearedAt(LocalDateTime.now());
            f.setClosedAt(LocalDateTime.now());
            save(f);
            d.put("outcome", "PASSED");
            history(ITEM_FINDING, f.getId(), "REVALIDATED", from, DQ_RESOLVED,
                    "Revalidated - Passed: the condition is no longer present in the source records", null, d);
        }
        store.updateCounts(f.getFacilityId(), f.getPersonUuid());
        return queryService.finding(id);
    }

    public AhdItemDetailDto escalateFinding(long id, AhdRequests.Escalate request) {
        AhdFinding f = openFinding(id);
        String from = f.getStatus();
        f.setStatus(DQ_ESCALATED);
        f.setEscalationLevel(request.getLevel().trim());
        save(f);
        history(ITEM_FINDING, f.getId(), "ESCALATED", from, DQ_ESCALATED, request.getNote().trim(), LocalDate.now(),
                details("level", request.getLevel().trim(), "recipient", trim(request.getRecipient())));
        return queryService.finding(id);
    }

    public AhdItemDetailDto closeFindingByException(long id, AhdRequests.Note request) {
        AhdFinding f = openFinding(id);
        String from = f.getStatus();
        f.setStatus(DQ_CLOSED_EXCEPTION);
        f.setClosedAt(LocalDateTime.now());
        save(f);
        history(ITEM_FINDING, f.getId(), "CLOSED_BY_EXCEPTION", from, DQ_CLOSED_EXCEPTION, request.getNote().trim(), null,
                details("approver", access.userName()));
        store.updateCounts(f.getFacilityId(), f.getPersonUuid());
        return queryService.finding(id);
    }

    // helpers

    private AhdAction openAction(long id) {
        AhdAction a = actionRepository.findByIdAndFacilityId(id, access.facilityId())
                .orElseThrow(() -> new EntityNotFoundException(AhdAction.class, "id", String.valueOf(id)));
        if (ACTION_CLOSED_EXCEPTION.equals(a.getStatus())) {
            throw new IllegalArgumentException("This action was closed by an approved exception and can't be changed.");
        }
        if (ACTION_CLOSED.contains(a.getStatus())) {
            throw new IllegalArgumentException("This action is closed. It reopens automatically if the rule finds it outstanding again.");
        }
        return a;
    }

    private AhdFinding openFinding(long id) {
        AhdFinding f = findingRepository.findByIdAndFacilityId(id, access.facilityId())
                .orElseThrow(() -> new EntityNotFoundException(AhdFinding.class, "id", String.valueOf(id)));
        if (DQ_CLOSED_EXCEPTION.equals(f.getStatus())) {
            throw new IllegalArgumentException("This finding was closed by an approved exception and can't be changed.");
        }
        if (DQ_CLOSED.contains(f.getStatus())) {
            throw new IllegalArgumentException("This finding is closed. It reopens automatically if the problem is found again.");
        }
        return f;
    }

    // Only users with access to the facility can be made responsible. The name is compared exactly,
    // without trimming: some usernames end with a space ("ANEMA " and "ANEMA" are two different people).
    private String assignee(Long facilityId, String name) {
        String assignee = name;
        boolean allowed = cbsClinical.assignableUsers(facilityId).stream().anyMatch(u -> assignee.equals(u.getUserName()));
        if (!allowed) {
            throw new IllegalArgumentException("This user does not have access to the facility and can't be assigned");
        }
        return assignee;
    }

    private void save(AhdAction a) {
        a.setUpdatedAt(LocalDateTime.now());
        actionRepository.save(a);
    }

    private void save(AhdFinding f) {
        f.setUpdatedAt(LocalDateTime.now());
        findingRepository.save(f);
    }

    private void history(String type, Long id, String action, String from, String to, String note, LocalDate actionDate,
                         Map<String, Object> details) {
        AhdHistory h = new AhdHistory();
        h.setItemType(type);
        h.setItemId(id);
        h.setAction(action);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setNote(note);
        h.setActionDate(actionDate);
        h.setDetails(details);
        h.setPerformedBy(access.userName());
        h.setPerformedAt(LocalDateTime.now());
        historyRepository.save(h);
    }

    // key, value, key, value...; null values are left out
    private static Map<String, Object> details(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i + 1] != null) {
                out.put(String.valueOf(pairs[i]), pairs[i + 1]);
            }
        }
        return out;
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String trim(String s) {
        return blank(s) ? null : s.trim();
    }
}
