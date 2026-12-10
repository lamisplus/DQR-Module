package org.lamisplus.modules.dqr.repository.ahd;

/**
 * SQL pieces shared by the AHD list and report queries.
 * Date parameters are passed as yyyy-MM-dd strings and cast here, because a null date parameter
 * binds as bytea in native queries.
 */
final class AhdSql {
    private AhdSql() {
    }

    static final String FROM = "COALESCE(CAST(CAST(:fromDate AS VARCHAR) AS DATE), DATE '1900-01-01')";
    static final String TO = "COALESCE(CAST(CAST(:toDate AS VARCHAR) AS DATE), DATE '9999-12-31')";

    // A criterion counts in the period when the record that made the client qualify is dated in it.
    // Written out in full because @Query values must be compile-time constants.
    static final String R1 = "(s.sel_recent_art = 'QUALIFIES' AND s.sel_recent_art_date BETWEEN " + FROM + " AND " + TO + ")";
    static final String R2 = "(s.sel_under_five = 'QUALIFIES' AND s.sel_under_five_date BETWEEN " + FROM + " AND " + TO + ")";
    static final String R3 = "(s.sel_unsuppressed = 'QUALIFIES' AND s.sel_unsuppressed_date BETWEEN " + FROM + " AND " + TO + ")";
    static final String R4 = "(s.sel_low_level = 'QUALIFIES' AND s.sel_low_level_date BETWEEN " + FROM + " AND " + TO + ")";
    static final String R5 = "(s.sel_restarted = 'QUALIFIES' AND s.sel_restarted_date BETWEEN " + FROM + " AND " + TO + ")";
    static final String QUALIFIES_IN_PERIOD = "(" + R1 + " OR " + R2 + " OR " + R3 + " OR " + R4 + " OR " + R5 + ")";

    // criterion filter: SEL-01..SEL-05
    static final String CRITERION_STATUS = "(CASE CAST(:criterion AS VARCHAR) WHEN 'SEL-01' THEN s.sel_recent_art " +
            "WHEN 'SEL-02' THEN s.sel_under_five WHEN 'SEL-03' THEN s.sel_unsuppressed WHEN 'SEL-04' THEN s.sel_low_level " +
            "WHEN 'SEL-05' THEN s.sel_restarted END)";
    static final String CRITERION_DATE = "(CASE CAST(:criterion AS VARCHAR) WHEN 'SEL-01' THEN s.sel_recent_art_date " +
            "WHEN 'SEL-02' THEN s.sel_under_five_date WHEN 'SEL-03' THEN s.sel_unsuppressed_date WHEN 'SEL-04' THEN s.sel_low_level_date " +
            "WHEN 'SEL-05' THEN s.sel_restarted_date " +
            "ELSE LEAST(CASE WHEN s.sel_recent_art = 'QUALIFIES' THEN s.sel_recent_art_date END, " +
            "           CASE WHEN s.sel_under_five = 'QUALIFIES' THEN s.sel_under_five_date END, " +
            "           CASE WHEN s.sel_unsuppressed = 'QUALIFIES' THEN s.sel_unsuppressed_date END, " +
            "           CASE WHEN s.sel_low_level = 'QUALIFIES' THEN s.sel_low_level_date END, " +
            "           CASE WHEN s.sel_restarted = 'QUALIFIES' THEN s.sel_restarted_date END) END)";

    static final String ACTION_CLOSED = "('COMPLETED', 'NO_LONGER_APPLICABLE', 'CLOSED_EXCEPTION')";
    static final String DQ_CLOSED = "('RESOLVED', 'CLOSED_EXCEPTION')";

    /**
     * Clinical actions and DQ findings as one worklist. overdue = past due and still open;
     * unassignedTooLong = nobody assigned after :unassignedDays days.
     */
    static final String ITEMS = "(" +
            "SELECT 'ACTION' AS item_type, a.id, a.person_uuid, s.patient_id, s.hospital_number, a.rule_code, " +
            "  a.action_name AS title, a.trigger_reason AS detail, a.priority, COALESCE(a.criteria_label, s.criteria_label) AS criteria_label, " +
            "  CAST(a.first_detected_at AS DATE) AS date_identified, a.due_date, a.assigned_to, a.status, a.escalation_level, " +
            "  (a.due_date < CURRENT_DATE AND a.status NOT IN " + ACTION_CLOSED + ") AS overdue, " +
            "  (a.assigned_to IS NULL AND a.status NOT IN " + ACTION_CLOSED + " AND a.first_detected_at < CURRENT_DATE - CAST(:unassignedDays AS INTEGER)) AS unassigned_too_long, " +
            "  CAST(NULL AS VARCHAR) AS last_revalidation, " +
            "  (SELECT MAX(h.performed_at) FROM ahd_history h WHERE h.item_type = 'ACTION' AND h.item_id = a.id AND h.performed_by <> 'system') AS last_follow_up, " +
            "  (a.status NOT IN " + ACTION_CLOSED + ") AS outstanding " +
            "FROM ahd_action a LEFT JOIN ahd_client_summary s ON s.facility_id = a.facility_id AND s.person_uuid = a.person_uuid " +
            "WHERE a.facility_id = :facilityId " +
            "UNION ALL " +
            "SELECT 'FINDING', f.id, f.person_uuid, s.patient_id, s.hospital_number, f.rule_code, " +
            "  f.affected_field, f.description, f.severity, s.criteria_label, " +
            "  CAST(f.first_detected_at AS DATE), f.due_date, f.assigned_to, f.status, f.escalation_level, " +
            "  (f.due_date < CURRENT_DATE AND f.status NOT IN " + DQ_CLOSED + "), " +
            "  (f.assigned_to IS NULL AND f.status NOT IN " + DQ_CLOSED + " AND f.first_detected_at < CURRENT_DATE - CAST(:unassignedDays AS INTEGER)), " +
            "  f.last_revalidation, " +
            "  (SELECT MAX(h.performed_at) FROM ahd_history h WHERE h.item_type = 'FINDING' AND h.item_id = f.id AND h.performed_by <> 'system'), " +
            "  (f.status NOT IN " + DQ_CLOSED + ") " +
            "FROM ahd_finding f LEFT JOIN ahd_client_summary s ON s.facility_id = f.facility_id AND s.person_uuid = f.person_uuid " +
            "WHERE f.facility_id = :facilityId) i ";

    // status: OUTSTANDING, CLOSED or an exact status; flag: overdue, unassigned, escalated, supervisor
    static final String ITEM_WHERE = "WHERE (CAST(:itemType AS VARCHAR) IS NULL OR i.item_type = CAST(:itemType AS VARCHAR)) " +
            "AND (CAST(:status AS VARCHAR) IS NULL OR (CAST(:status AS VARCHAR) = 'OUTSTANDING' AND i.outstanding) " +
            "     OR (CAST(:status AS VARCHAR) = 'CLOSED' AND NOT i.outstanding) OR i.status = CAST(:status AS VARCHAR)) " +
            "AND (CAST(:assignedTo AS VARCHAR) IS NULL OR (CAST(:assignedTo AS VARCHAR) = 'UNASSIGNED' AND i.assigned_to IS NULL) " +
            "     OR i.assigned_to = CAST(:assignedTo AS VARCHAR)) " +
            "AND (CAST(:ruleCode AS VARCHAR) IS NULL OR i.rule_code = CAST(:ruleCode AS VARCHAR)) " +
            "AND (CAST(:criterion AS VARCHAR) IS NULL OR i.criteria_label ILIKE '%' || CAST(:criterion AS VARCHAR) || '%') " +
            "AND (CAST(:search AS VARCHAR) IS NULL OR i.patient_id ILIKE CAST(:search AS VARCHAR) OR i.hospital_number ILIKE CAST(:search AS VARCHAR)) " +
            "AND (CAST(:personUuid AS VARCHAR) IS NULL OR i.person_uuid = CAST(:personUuid AS VARCHAR)) " +
            "AND (CAST(:flag AS VARCHAR) IS NULL OR (CAST(:flag AS VARCHAR) = 'overdue' AND i.overdue) " +
            "     OR (CAST(:flag AS VARCHAR) = 'unassigned' AND i.assigned_to IS NULL AND i.outstanding) " +
            "     OR (CAST(:flag AS VARCHAR) = 'escalated' AND i.status = 'ESCALATED') " +
            "     OR (CAST(:flag AS VARCHAR) = 'supervisor' AND (i.overdue OR i.unassigned_too_long OR i.status = 'ESCALATED'))) " +
            "AND i.date_identified BETWEEN " + FROM + " AND " + TO + " ";

    static final String ITEM_COLUMNS = "SELECT i.item_type AS itemType, i.id AS id, i.person_uuid AS personUuid, i.patient_id AS patientId, " +
            "i.hospital_number AS hospitalNumber, i.rule_code AS ruleCode, i.title AS title, i.detail AS detail, i.priority AS priority, " +
            "i.criteria_label AS criteriaLabel, i.date_identified AS dateIdentified, i.due_date AS dueDate, i.assigned_to AS assignedTo, " +
            "i.status AS status, i.escalation_level AS escalationLevel, i.overdue AS overdue, i.unassigned_too_long AS unassignedTooLong, " +
            "i.last_revalidation AS lastRevalidation, i.last_follow_up AS lastFollowUp FROM ";
}
