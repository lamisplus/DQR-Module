package org.lamisplus.modules.dqr.service.ahd;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.extern.slf4j.Slf4j;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment;
import org.lamisplus.modules.dqr.domain.ahd.AhdRule;
import org.lamisplus.modules.dqr.domain.ahd.AhdSettings;
import org.lamisplus.modules.dqr.domain.ahd.AhdSource;
import org.lamisplus.modules.dqr.domain.cbs.PatientSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.lamisplus.modules.dqr.domain.ahd.AhdStatus.*;

/**
 * Bulk writes made by an AHD facility refresh, on JDBC batches for speed (see CbsStore).
 * Clinical tables are never written from here.
 *
 * Status changes the system makes on its own (FR-CA-07, US-10):
 * - a clinical action whose completion evidence now exists becomes COMPLETED;
 * - an action whose rule no longer applies becomes NO_LONGER_APPLICABLE (not counted as care given);
 * - a DQ finding no longer produced becomes RESOLVED with "Revalidated - Passed";
 * - a resolved item that comes back is reopened, keeping its history.
 * Items closed by an approved exception stay closed.
 */
@Slf4j
@Repository
public class AhdStore {

    public static final String SYSTEM_USER = "system";
    private static final int BATCH = 1000;

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public AhdStore(@Qualifier("ahdJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Saves one facility's refresh inside the caller's transaction. Returns {qualifying, active findings, open actions}. */
    public int[] saveFacility(long runId, Long facilityId, LocalDate asOf, AhdSettings cfg,
                              Map<String, AhdSource> sources, Map<String, AhdAssessment> assessments) {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        int findings = syncFindings(facilityId, assessments, cfg, now);
        int actions = syncActions(facilityId, assessments, cfg, now);
        int qualifying = replaceSummaries(runId, facilityId, asOf, sources, assessments);
        updateCounts(facilityId, null);
        return new int[]{qualifying, findings, actions};
    }

    /** Re-counts open DQ flags and outstanding actions on the summary. Pass a person to update one client. */
    public void updateCounts(Long facilityId, String personUuid) {
        String person = personUuid == null ? "" : " AND s.person_uuid = :person";
        jdbc.update("UPDATE ahd_client_summary s SET " +
                        "open_flags = (SELECT COUNT(*) FROM ahd_finding f WHERE f.facility_id = s.facility_id AND f.person_uuid = s.person_uuid " +
                        "              AND f.status NOT IN " + DQ_CLOSED_SQL + "), " +
                        "open_actions = (SELECT COUNT(*) FROM ahd_action a WHERE a.facility_id = s.facility_id AND a.person_uuid = s.person_uuid " +
                        "              AND a.status NOT IN " + ACTION_CLOSED_SQL + ") " +
                        "WHERE s.facility_id = :facilityId" + person,
                new MapSqlParameterSource("facilityId", facilityId).addValue("person", personUuid));
    }

    // Summary

    private int replaceSummaries(long runId, Long facilityId, LocalDate asOf, Map<String, AhdSource> sources,
                                 Map<String, AhdAssessment> assessments) {
        jdbc.update("DELETE FROM ahd_client_summary WHERE facility_id = :facilityId", new MapSqlParameterSource("facilityId", facilityId));
        List<SqlParameterSource> rows = new ArrayList<>();
        int qualifying = 0;
        for (AhdAssessment a : assessments.values()) {
            boolean q = a.qualifies();
            if (!q && a.getFindings().isEmpty()) {
                continue;
            }
            qualifying += q ? 1 : 0;
            PatientSource p = sources.get(a.getPersonUuid()).getPatient();
            MapSqlParameterSource r = new MapSqlParameterSource("facilityId", facilityId).addValue("person", a.getPersonUuid())
                    .addValue("patientId", p.getPatientId()).addValue("hospitalNumber", p.getHospitalNumber())
                    .addValue("sex", p.getSex()).addValue("dob", p.getDateOfBirth()).addValue("age", a.getAgeYears())
                    .addValue("treatment", a.getTreatmentStatus())
                    .addValue("criteria", q ? a.criteriaLabel() : null)
                    .addValue("classification", a.getClassification().getOutcome())
                    .addValue("basis", a.getClassification().getBasis() != null ? a.getClassification().getBasis() : a.getClassification().getReason())
                    .addValue("asOf", asOf).addValue("runId", runId);
            criterion(r, a, AhdRule.SEL_01, "recentArt");
            criterion(r, a, AhdRule.SEL_02, "underFive");
            criterion(r, a, AhdRule.SEL_03, "unsuppressed");
            criterion(r, a, AhdRule.SEL_04, "lowLevel");
            criterion(r, a, AhdRule.SEL_05, "restarted");
            rows.add(r);
        }
        batch("INSERT INTO ahd_client_summary (facility_id, person_uuid, patient_id, hospital_number, sex, date_of_birth, age_years, " +
                "treatment_status, sel_recent_art, sel_recent_art_date, sel_under_five, sel_under_five_date, sel_unsuppressed, " +
                "sel_unsuppressed_date, sel_low_level, sel_low_level_date, sel_restarted, sel_restarted_date, criteria_label, " +
                "classification, classification_basis, as_of_date, run_id) VALUES (:facilityId, :person, :patientId, :hospitalNumber, " +
                ":sex, :dob, :age, :treatment, :recentArt, :recentArtDate, :underFive, :underFiveDate, :unsuppressed, :unsuppressedDate, " +
                ":lowLevel, :lowLevelDate, :restarted, :restartedDate, :criteria, :classification, :basis, :asOf, :runId)", rows);
        return qualifying;
    }

    private static void criterion(MapSqlParameterSource r, AhdAssessment a, AhdRule rule, String name) {
        AhdAssessment.Criterion c = a.criterion(rule);
        r.addValue(name, c.getOutcome());
        r.addValue(name + "Date", QUALIFIES.equals(c.getOutcome()) ? c.getEvidenceDate() : null);
    }

    // DQ findings

    private int syncFindings(Long facilityId, Map<String, AhdAssessment> assessments, AhdSettings cfg, Timestamp now) {
        Map<String, Object[]> existing = new HashMap<>(); // dedup_key -> {id, active, status}
        jdbc.query("SELECT id, dedup_key, active, status FROM ahd_finding WHERE facility_id = :facilityId",
                new MapSqlParameterSource("facilityId", facilityId),
                rs -> {
                    existing.put(rs.getString("dedup_key"), new Object[]{rs.getLong("id"), rs.getBoolean("active"), rs.getString("status")});
                });
        Map<String, AhdAssessment.FindingResult> current = new LinkedHashMap<>();
        Map<String, String> personOf = new HashMap<>();
        for (AhdAssessment a : assessments.values()) {
            for (AhdAssessment.FindingResult f : a.getFindings()) {
                if (current.putIfAbsent(f.getDedupKey(), f) == null) {
                    personOf.put(f.getDedupKey(), a.getPersonUuid());
                }
            }
        }

        List<SqlParameterSource> inserts = new ArrayList<>();
        List<SqlParameterSource> updates = new ArrayList<>();
        List<Long> reopened = new ArrayList<>();
        for (AhdAssessment.FindingResult f : current.values()) {
            MapSqlParameterSource row = new MapSqlParameterSource("facilityId", facilityId).addValue("person", personOf.get(f.getDedupKey()))
                    .addValue("ruleCode", f.getRule().getCode()).addValue("ruleVersion", f.getRule().getVersion())
                    .addValue("category", f.getRule().getGroup()).addValue("severity", severity(f.getRule()))
                    .addValue("field", f.getAffectedField()).addValue("description", f.getDescription())
                    .addValue("evidence", toJson(f.getEvidence())).addValue("sourceTable", f.getSourceTable())
                    .addValue("sourceRecord", f.getSourceRecord()).addValue("eventDate", f.getEventDate())
                    .addValue("dedupKey", f.getDedupKey()).addValue("now", now)
                    .addValue("due", LocalDate.now().plusDays(cfg.getDqDueDays()));
            Object[] old = existing.get(f.getDedupKey());
            if (old == null) {
                inserts.add(row);
            } else {
                updates.add(row.addValue("id", old[0]));
                if (DQ_RESOLVED.equals(old[2])) {
                    reopened.add((Long) old[0]);
                }
            }
        }
        List<Long> cleared = new ArrayList<>();
        existing.forEach((key, old) -> {
            if ((Boolean) old[1] && !current.containsKey(key)) {
                cleared.add((Long) old[0]);
            }
        });

        batch("INSERT INTO ahd_finding (facility_id, person_uuid, rule_code, rule_version, category, severity, affected_field, " +
                "description, evidence, source_table, source_record, event_date, dedup_key, active, status, due_date, " +
                "first_detected_at, last_detected_at, updated_at) VALUES (:facilityId, :person, :ruleCode, :ruleVersion, :category, " +
                ":severity, :field, :description, CAST(:evidence AS jsonb), :sourceTable, :sourceRecord, :eventDate, :dedupKey, TRUE, " +
                "'" + DQ_OPEN + "', :due, :now, :now, :now)", inserts);
        jdbc.update("INSERT INTO ahd_history (item_type, item_id, action, to_status, note, performed_by, performed_at) " +
                        "SELECT 'FINDING', id, 'CREATED', status, 'Finding identified by the data refresh', :user, :now FROM ahd_finding " +
                        "WHERE facility_id = :facilityId AND first_detected_at = :now",
                new MapSqlParameterSource("facilityId", facilityId).addValue("now", now).addValue("user", SYSTEM_USER));
        batch("UPDATE ahd_finding SET rule_version = :ruleVersion, description = :description, evidence = CAST(:evidence AS jsonb), " +
                "event_date = :eventDate, active = TRUE, last_detected_at = :now, cleared_at = NULL WHERE id = :id", updates);

        for (List<Long> chunk : chunks(reopened)) {
            MapSqlParameterSource p = new MapSqlParameterSource("ids", chunk).addValue("now", now).addValue("user", SYSTEM_USER)
                    .addValue("due", LocalDate.now().plusDays(cfg.getDqDueDays()));
            jdbc.update("INSERT INTO ahd_history (item_type, item_id, action, from_status, to_status, note, performed_by, performed_at) " +
                    "SELECT 'FINDING', id, 'REOPENED', status, '" + DQ_OPEN + "', 'Revalidated - Still Failing: the problem was found again', " +
                    ":user, :now FROM ahd_finding WHERE id IN (:ids)", p);
            jdbc.update("UPDATE ahd_finding SET status = '" + DQ_OPEN + "', closed_at = NULL, due_date = :due, " +
                    "last_revalidation = 'FAILED', last_revalidated_at = :now, updated_at = :now WHERE id IN (:ids)", p);
        }
        for (List<Long> chunk : chunks(cleared)) {
            MapSqlParameterSource p = new MapSqlParameterSource("ids", chunk).addValue("now", now).addValue("user", SYSTEM_USER);
            jdbc.update("INSERT INTO ahd_history (item_type, item_id, action, from_status, to_status, note, performed_by, performed_at) " +
                    "SELECT 'FINDING', id, 'AUTO_RESOLVED', status, '" + DQ_RESOLVED + "', " +
                    "'Revalidated - Passed: the condition is no longer present in the source records', :user, :now " +
                    "FROM ahd_finding WHERE id IN (:ids) AND status NOT IN " + DQ_CLOSED_SQL, p);
            jdbc.update("UPDATE ahd_finding SET status = CASE WHEN status IN " + DQ_CLOSED_SQL + " THEN status ELSE '" + DQ_RESOLVED + "' END, " +
                    "closed_at = CASE WHEN status IN " + DQ_CLOSED_SQL + " THEN closed_at ELSE CAST(:now AS TIMESTAMP) END, " +
                    "active = FALSE, cleared_at = :now, last_revalidation = 'PASSED', last_revalidated_at = :now, updated_at = :now " +
                    "WHERE id IN (:ids)", p);
        }
        return current.size();
    }

    // Clinical actions

    private int syncActions(Long facilityId, Map<String, AhdAssessment> assessments, AhdSettings cfg, Timestamp now) {
        Map<String, Object[]> existing = new HashMap<>(); // dedup_key -> {id, status, person, rule}
        jdbc.query("SELECT id, dedup_key, status, person_uuid, rule_code FROM ahd_action WHERE facility_id = :facilityId",
                new MapSqlParameterSource("facilityId", facilityId),
                rs -> {
                    existing.put(rs.getString("dedup_key"), new Object[]{rs.getLong("id"), rs.getString("status"),
                            rs.getString("person_uuid"), rs.getString("rule_code")});
                });

        Map<String, AhdAssessment.ActionResult> required = new LinkedHashMap<>();
        Map<String, AhdAssessment> ownerOf = new HashMap<>();
        for (AhdAssessment a : assessments.values()) {
            for (AhdAssessment.ActionResult r : a.getActions()) {
                if (ACTION_REQUIRED.equals(r.getOutcome()) && r.getDedupKey() != null && required.putIfAbsent(r.getDedupKey(), r) == null) {
                    ownerOf.put(r.getDedupKey(), a);
                }
            }
        }

        List<SqlParameterSource> inserts = new ArrayList<>();
        List<SqlParameterSource> touches = new ArrayList<>();
        List<SqlParameterSource> transitions = new ArrayList<>();
        for (AhdAssessment.ActionResult r : required.values()) {
            AhdAssessment owner = ownerOf.get(r.getDedupKey());
            MapSqlParameterSource row = new MapSqlParameterSource("facilityId", facilityId).addValue("person", owner.getPersonUuid())
                    .addValue("ruleCode", r.getRule().getCode()).addValue("ruleVersion", r.getRule().getVersion())
                    .addValue("name", r.getRule().getTitle()).addValue("priority", r.getRule().getGroup())
                    .addValue("criteria", owner.criteriaLabel()).addValue("reason", r.getReason())
                    .addValue("evidence", toJson(r.getEvidence())).addValue("sourceTable", r.getSourceTable())
                    .addValue("sourceRecord", r.getSourceRecord()).addValue("triggerDate", r.getTriggerDate())
                    .addValue("due", LocalDate.now().plusDays(cfg.actionDueDays(r.getRule().getGroup())))
                    .addValue("dedupKey", r.getDedupKey()).addValue("now", now);
            Object[] old = existing.get(r.getDedupKey());
            if (old == null) {
                inserts.add(row);
            } else {
                touches.add(row.addValue("id", old[0]));
                // completed or no longer applicable by the system, but required again: reopen
                if (ACTION_COMPLETED.equals(old[1]) || ACTION_NOT_APPLICABLE.equals(old[1])) {
                    transitions.add(transition((Long) old[0], (String) old[1], ACTION_PENDING, "REOPENED",
                            "The action is required again: " + r.getReason(), now));
                }
            }
        }

        // Open actions not required any more: completed when this period's completion evidence now
        // exists, otherwise no longer applicable (client stopped qualifying, superseded, or can't be verified).
        Map<String, AhdAssessment.ActionResult> evaluated = new HashMap<>();
        for (AhdAssessment a : assessments.values()) {
            for (AhdAssessment.ActionResult r : a.getActions()) {
                if (r.getDedupKey() != null) {
                    evaluated.putIfAbsent(r.getDedupKey(), r);
                }
            }
        }
        existing.forEach((key, old) -> {
            String status = (String) old[1];
            if (required.containsKey(key) || ACTION_CLOSED.contains(status)) {
                return;
            }
            AhdAssessment.ActionResult now2 = evaluated.get(key);
            if (now2 != null && COMPLETED.equals(now2.getOutcome())) {
                transitions.add(transition((Long) old[0], status, ACTION_COMPLETED, "AUTO_COMPLETED",
                        "Completion evidence found in the source records: " + now2.getReason(), now));
            } else {
                AhdAssessment owner = assessments.get((String) old[2]);
                String why;
                if (owner == null) {
                    why = "The client is no longer in this facility's HIV records";
                } else if (now2 != null) {
                    why = now2.getReason();
                } else if (!owner.qualifies()) {
                    why = "The client no longer meets any AHD monitoring criterion";
                } else if (required.values().stream().anyMatch(r -> r.getRule().getCode().equals(old[3])
                        && owner.getPersonUuid().equals(ownerOf.get(r.getDedupKey()).getPersonUuid()))) {
                    why = "Replaced by a newer action for the same rule (new assessment period)";
                } else {
                    why = "No longer indicated under the current assessment";
                }
                transitions.add(transition((Long) old[0], status, ACTION_NOT_APPLICABLE, "NO_LONGER_APPLICABLE", why, now));
            }
        });

        batch("INSERT INTO ahd_action (facility_id, person_uuid, rule_code, rule_version, action_name, priority, criteria_label, " +
                "trigger_reason, evidence, source_table, source_record, trigger_date, due_date, dedup_key, active, status, " +
                "first_detected_at, last_detected_at, updated_at) VALUES (:facilityId, :person, :ruleCode, :ruleVersion, :name, :priority, " +
                ":criteria, :reason, CAST(:evidence AS jsonb), :sourceTable, :sourceRecord, :triggerDate, :due, :dedupKey, TRUE, " +
                "'" + ACTION_PENDING + "', :now, :now, :now)", inserts);
        jdbc.update("INSERT INTO ahd_history (item_type, item_id, action, to_status, note, performed_by, performed_at) " +
                        "SELECT 'ACTION', id, 'CREATED', status, trigger_reason, :user, :now FROM ahd_action " +
                        "WHERE facility_id = :facilityId AND first_detected_at = :now",
                new MapSqlParameterSource("facilityId", facilityId).addValue("now", now).addValue("user", SYSTEM_USER));
        batch("UPDATE ahd_action SET criteria_label = :criteria, trigger_reason = :reason, evidence = CAST(:evidence AS jsonb), " +
                "active = TRUE, last_detected_at = :now, cleared_at = NULL WHERE id = :id", touches);
        batch("INSERT INTO ahd_history (item_type, item_id, action, from_status, to_status, note, performed_by, performed_at) " +
                "VALUES ('ACTION', :id, :action, :fromStatus, :toStatus, :note, '" + SYSTEM_USER + "', :now)", transitions);
        // the driver sends timestamps untyped, and inside CASE ... THEN NULL Postgres would read them as text
        batch("UPDATE ahd_action SET status = :toStatus, active = (CAST(:toStatus AS VARCHAR) = '" + ACTION_PENDING + "'), " +
                "closed_at = CASE WHEN CAST(:toStatus AS VARCHAR) = '" + ACTION_PENDING + "' THEN NULL ELSE CAST(:now AS TIMESTAMP) END, " +
                "cleared_at = CASE WHEN CAST(:toStatus AS VARCHAR) = '" + ACTION_PENDING + "' THEN NULL ELSE CAST(:now AS TIMESTAMP) END, " +
                "updated_at = :now WHERE id = :id", transitions);
        return required.size();
    }

    private static MapSqlParameterSource transition(Long id, String from, String to, String action, String note, Timestamp now) {
        return new MapSqlParameterSource("id", id).addValue("fromStatus", from).addValue("toStatus", to)
                .addValue("action", action).addValue("note", note).addValue("now", now);
    }

    // Missing evidence is Medium, conflicting values and the blocking VL chronology High
    static String severity(AhdRule rule) {
        switch (rule) {
            case DQ_05:
            case DQ_07:
                return "High";
            case DQ_01:
            case DQ_03:
            case DQ_06:
            case DQ_08:
                return "Medium";
            default:
                return "Low";
        }
    }

    private void batch(String sql, List<SqlParameterSource> rows) {
        for (int i = 0; i < rows.size(); i += BATCH) {
            List<SqlParameterSource> part = rows.subList(i, Math.min(rows.size(), i + BATCH));
            jdbc.batchUpdate(sql, part.toArray(new SqlParameterSource[0]));
        }
    }

    private static List<List<Long>> chunks(List<Long> ids) {
        List<List<Long>> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += BATCH) {
            out.add(ids.subList(i, Math.min(ids.size(), i + BATCH)));
        }
        return out;
    }

    String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("Could not write AHD json: {}", e.getMessage());
            return "{}";
        }
    }
}
