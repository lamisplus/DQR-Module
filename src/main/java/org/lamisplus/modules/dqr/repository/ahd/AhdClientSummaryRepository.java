package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.entity.AhdClientSummary;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

import static org.lamisplus.modules.dqr.repository.ahd.AhdSql.*;

/**
 * Dashboard cards, the AHD Client List and the worklists. Rows with no criteria_label are clients
 * who don't qualify but have a blocking DQ finding; they never count as AHD clients.
 */
@Repository
public interface AhdClientSummaryRepository extends JpaRepository<AhdClientSummary, AhdClientSummary.Key> {

    Optional<AhdClientSummary> findByFacilityIdAndPersonUuid(Long facilityId, String personUuid);

    // AC-02-02 / AC-02-03: unique clients for the three summary cards, overlapping counts per criterion
    @Query(nativeQuery = true, value = "SELECT COUNT(*) FILTER (WHERE q) AS ahdClients, " +
            "COUNT(*) FILTER (WHERE q AND open_flags > 0) AS clientsWithFlags, " +
            "COUNT(*) FILTER (WHERE q AND open_actions > 0) AS clientsWithActions, " +
            "COUNT(*) FILTER (WHERE r1) AS recentArt, COUNT(*) FILTER (WHERE r2) AS underFive, " +
            "COUNT(*) FILTER (WHERE r3) AS unsuppressed, COUNT(*) FILTER (WHERE r4) AS lowLevel, COUNT(*) FILTER (WHERE r5) AS restarted, " +
            "COUNT(*) FILTER (WHERE q AND classification = 'YES') AS ahdYes, COUNT(*) FILTER (WHERE q AND classification = 'NO') AS ahdNo, " +
            "COUNT(*) FILTER (WHERE q AND classification = 'UNABLE_TO_DETERMINE') AS ahdUnable " +
            "FROM (SELECT s.open_flags, s.open_actions, s.classification, " + R1 + " AS r1, " + R2 + " AS r2, " + R3 + " AS r3, " +
            R4 + " AS r4, " + R5 + " AS r5, " + QUALIFIES_IN_PERIOD + " AS q FROM ahd_client_summary s WHERE s.facility_id = :facilityId) x")
    AhdRows.OverviewCounts overviewCounts(@Param("facilityId") Long facilityId, @Param("fromDate") String fromDate,
                                          @Param("toDate") String toDate);

    String CLIENT_WHERE = " FROM ahd_client_summary s LEFT JOIN base_organisation_unit o ON o.id = s.facility_id " +
            "WHERE s.facility_id = :facilityId " +
            "AND (CAST(:scope AS VARCHAR) = 'all' OR s.criteria_label IS NOT NULL) " +
            "AND (CAST(:search AS VARCHAR) IS NULL OR s.patient_id ILIKE CAST(:search AS VARCHAR) OR s.hospital_number ILIKE CAST(:search AS VARCHAR)) " +
            "AND (CAST(:criterion AS VARCHAR) IS NULL OR " + CRITERION_STATUS + " = 'QUALIFIES') " +
            "AND (CAST(:classification AS VARCHAR) IS NULL OR s.classification = CAST(:classification AS VARCHAR)) " +
            "AND (CAST(:flags AS VARCHAR) IS NULL OR (CAST(:flags AS VARCHAR) = 'with' AND s.open_flags > 0) " +
            "     OR (CAST(:flags AS VARCHAR) = 'without' AND s.open_flags = 0)) " +
            "AND (CAST(:actions AS VARCHAR) IS NULL OR (CAST(:actions AS VARCHAR) = 'with' AND s.open_actions > 0) " +
            "     OR (CAST(:actions AS VARCHAR) = 'without' AND s.open_actions = 0)) " +
            "AND ((CAST(:fromDate AS VARCHAR) IS NULL AND CAST(:toDate AS VARCHAR) IS NULL) " +
            "     OR (CAST(:criterion AS VARCHAR) IS NOT NULL AND " + CRITERION_DATE + " BETWEEN " + FROM + " AND " + TO + ") " +
            "     OR (CAST(:criterion AS VARCHAR) IS NULL AND " + QUALIFIES_IN_PERIOD + "))";

    @Query(nativeQuery = true, value = "SELECT s.person_uuid AS personUuid, s.patient_id AS patientId, s.hospital_number AS hospitalNumber, " +
            "o.name AS facilityName, s.sex AS sex, s.age_years AS ageYears, s.treatment_status AS treatmentStatus, " +
            "s.criteria_label AS criteriaLabel, s.classification AS classification, " + CRITERION_DATE + " AS criterionDate, " +
            "s.open_flags AS openFlags, s.open_actions AS openActions, s.as_of_date AS asOfDate" + CLIENT_WHERE,
            countQuery = "SELECT COUNT(*)" + CLIENT_WHERE)
    Page<AhdRows.ClientRow> clients(@Param("facilityId") Long facilityId, @Param("scope") String scope, @Param("search") String search,
                                    @Param("criterion") String criterion, @Param("classification") String classification,
                                    @Param("flags") String flags, @Param("actions") String actions,
                                    @Param("fromDate") String fromDate, @Param("toDate") String toDate, Pageable pageable);

    // urgent / high first, then the earliest due; fixed here because Spring can't find the alias in a union
    @Query(nativeQuery = true, value = ITEM_COLUMNS + ITEMS + ITEM_WHERE + "ORDER BY i.outstanding DESC, " +
            "(i.priority IN ('Urgent', 'High')) DESC, i.due_date NULLS LAST, i.id", countQuery = "SELECT COUNT(*) FROM " + ITEMS + ITEM_WHERE)
    Page<AhdRows.ItemRow> items(@Param("facilityId") Long facilityId, @Param("unassignedDays") int unassignedDays,
                                @Param("itemType") String itemType, @Param("status") String status,
                                @Param("assignedTo") String assignedTo, @Param("ruleCode") String ruleCode,
                                @Param("criterion") String criterion, @Param("search") String search,
                                @Param("personUuid") String personUuid, @Param("flag") String flag,
                                @Param("fromDate") String fromDate, @Param("toDate") String toDate, Pageable pageable);

    // Report and worklist cards, over the same filtered items
    @Query(nativeQuery = true, value = "SELECT " +
            "COUNT(DISTINCT i.person_uuid) FILTER (WHERE i.item_type = 'ACTION' AND i.outstanding) AS clientsWithOutstandingActions, " +
            "COUNT(*) FILTER (WHERE i.item_type = 'ACTION' AND i.outstanding) AS outstandingActions, " +
            "COUNT(*) FILTER (WHERE i.item_type = 'ACTION' AND i.status = 'COMPLETED') AS completedActions, " +
            "COUNT(*) FILTER (WHERE i.item_type = 'FINDING' AND i.outstanding) AS unresolvedFindings, " +
            "COUNT(DISTINCT i.person_uuid) FILTER (WHERE i.item_type = 'FINDING' AND i.outstanding) AS clientsWithFindings, " +
            "COUNT(*) FILTER (WHERE i.item_type = 'FINDING' AND i.status = 'RESOLVED') AS resolvedFindings, " +
            "COUNT(*) FILTER (WHERE i.outstanding AND i.assigned_to IS NOT NULL) AS assignedForReview, " +
            "COUNT(*) FILTER (WHERE i.outstanding AND i.assigned_to IS NULL) AS unassigned, " +
            "COUNT(*) FILTER (WHERE i.overdue) AS overdue, " +
            "COUNT(*) FILTER (WHERE i.status = 'ESCALATED') AS escalated, " +
            "COUNT(*) FILTER (WHERE i.overdue OR i.unassigned_too_long OR i.status = 'ESCALATED') AS supervisorReview " +
            "FROM " + ITEMS + ITEM_WHERE)
    ItemCounts itemCounts(@Param("facilityId") Long facilityId, @Param("unassignedDays") int unassignedDays,
                          @Param("itemType") String itemType, @Param("status") String status,
                          @Param("assignedTo") String assignedTo, @Param("ruleCode") String ruleCode,
                          @Param("criterion") String criterion, @Param("search") String search,
                          @Param("personUuid") String personUuid, @Param("flag") String flag,
                          @Param("fromDate") String fromDate, @Param("toDate") String toDate);

    @Query(nativeQuery = true, value = "SELECT i.title AS name, COUNT(*) AS count FROM " + ITEMS + ITEM_WHERE + " GROUP BY 1 ORDER BY 2 DESC")
    List<AhdRows.NameCount> itemsByTitle(@Param("facilityId") Long facilityId, @Param("unassignedDays") int unassignedDays,
                                         @Param("itemType") String itemType, @Param("status") String status,
                                         @Param("assignedTo") String assignedTo, @Param("ruleCode") String ruleCode,
                                         @Param("criterion") String criterion, @Param("search") String search,
                                         @Param("personUuid") String personUuid, @Param("flag") String flag,
                                         @Param("fromDate") String fromDate, @Param("toDate") String toDate);

    @Query(nativeQuery = true, value = "SELECT DISTINCT assigned_to FROM (SELECT assigned_to FROM ahd_action WHERE facility_id = :facilityId " +
            "UNION SELECT assigned_to FROM ahd_finding WHERE facility_id = :facilityId) a WHERE assigned_to IS NOT NULL ORDER BY 1")
    List<String> assignees(@Param("facilityId") Long facilityId);

    interface ItemCounts {
        Long getClientsWithOutstandingActions();
        Long getOutstandingActions();
        Long getCompletedActions();
        Long getUnresolvedFindings();
        Long getClientsWithFindings();
        Long getResolvedFindings();
        Long getAssignedForReview();
        Long getUnassigned();
        Long getOverdue();
        Long getEscalated();
        Long getSupervisorReview();
    }
}
