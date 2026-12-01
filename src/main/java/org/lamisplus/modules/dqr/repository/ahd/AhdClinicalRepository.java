package org.lamisplus.modules.dqr.repository.ahd;

import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.lamisplus.modules.dqr.domain.entity.DQA;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Read-only queries for the records only AHD needs. Everything else (patients, refills, viral
 * loads, EAC, ART commencement, tracking) comes from CbsClinicalRepository through the CBS loader.
 * Bound to the DQA entity like the other DQR repositories. personUuid null = whole facility.
 */
@Repository
public interface AhdClinicalRepository extends JpaRepository<DQA, Long> {

    // CD4, WHO stage, TB screening outcome and next appointment from each clinic visit.
    // tb_status holds either a codeset id ("67") or a codeset code, so both joins are tried.
    // cd_4 = 0 is how the form saves "not entered".
    @Query(nativeQuery = true, value = "SELECT c.uuid AS uuid, c.person_uuid AS personUuid, c.visit_date AS visitDate, " +
            "COALESCE(CAST(NULLIF(c.cd_4, 0) AS VARCHAR), CAST(c.cd4_flow_cytometry AS VARCHAR), NULLIF(TRIM(c.cd4_count), ''), " +
            "         NULLIF(TRIM(c.cd4_semi_quantitative), '')) AS cd4, " +
            "COALESCE(ws.display, cs.display) AS whoStage, " +
            "COALESCE(tb1.display, tb2.display, NULLIF(TRIM(c.tb_status), '')) AS tbStatus, " +
            "c.next_appointment AS nextAppointment FROM hiv_art_clinical c " +
            "LEFT JOIN base_application_codeset ws ON ws.id = c.who_staging_id " +
            "LEFT JOIN base_application_codeset cs ON cs.id = c.clinical_stage_id " +
            "LEFT JOIN base_application_codeset tb1 ON CAST(tb1.id AS VARCHAR) = TRIM(c.tb_status) " +
            "LEFT JOIN base_application_codeset tb2 ON tb2.code = TRIM(c.tb_status) " +
            "WHERE c.archived = 0 AND c.facility_id = :facilityId AND c.is_commencement IS NOT TRUE " +
            "AND (CAST(:personUuid AS VARCHAR) IS NULL OR c.person_uuid = CAST(:personUuid AS VARCHAR))")
    List<AhdRows.ClinicDetail> clinicDetails(@Param("facilityId") Long facilityId, @Param("personUuid") String personUuid);

    // Serum CrAg (69), CSF CrAg (70), TB-LAM (51) and GeneXpert (65), with the earliest accepted
    // sample and the latest result, the same way CBS reads viral loads.
    @Query(nativeQuery = true, value = "SELECT COALESCE(r.uuid, t.uuid) AS uuid, t.patient_uuid AS personUuid, lt.lab_test_name AS testName, " +
            "s.sample_date AS sampleDate, CAST(COALESCE(r.date_result_reported, r.date_assayed) AS DATE) AS resultDate, " +
            "r.result_reported AS resultReported FROM laboratory_test t " +
            "JOIN laboratory_labtest lt ON lt.id = t.lab_test_id " +
            "LEFT JOIN (SELECT DISTINCT ON (test_id) test_id, CAST(date_sample_collected AS DATE) AS sample_date " +
            "           FROM laboratory_sample WHERE archived = 0 AND facility_id = :facilityId " +
            "           AND COALESCE(sample_accepted, '') NOT ILIKE 'no%' AND COALESCE(sample_accepted, '') NOT ILIKE 'reject%' " +
            "           ORDER BY test_id, date_sample_collected NULLS LAST) s ON s.test_id = t.id " +
            "LEFT JOIN (SELECT DISTINCT ON (test_id) test_id, uuid, date_result_reported, date_assayed, result_reported " +
            "           FROM laboratory_result WHERE archived = 0 AND facility_id = :facilityId " +
            "           ORDER BY test_id, date_result_reported DESC NULLS LAST) r ON r.test_id = t.id " +
            "WHERE t.archived = 0 AND t.facility_id = :facilityId AND t.lab_test_id IN (69, 70, 51, 65) " +
            "AND (s.sample_date IS NOT NULL OR r.uuid IS NOT NULL) " +
            "AND (CAST(:personUuid AS VARCHAR) IS NULL OR t.patient_uuid = CAST(:personUuid AS VARCHAR))")
    List<AhdRows.LabResult> labResults(@Param("facilityId") Long facilityId, @Param("personUuid") String personUuid);

    // Next appointment, cotrimoxazole (regimen type 8) and TPT (type 15, or the IPT block) per refill
    @Query(nativeQuery = true, value = "SELECT p.uuid AS uuid, p.person_uuid AS personUuid, p.visit_date AS visitDate, " +
            "p.next_appointment AS nextAppointment, " +
            "EXISTS (SELECT 1 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(p.extra->'regimens') = 'array' THEN p.extra->'regimens' ELSE '[]' END) x " +
            "        JOIN hiv_regimen r ON CAST(r.id AS VARCHAR) = x->>'regimenId' WHERE r.regimen_type_id = 8) AS hasCtx, " +
            "(EXISTS (SELECT 1 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(p.extra->'regimens') = 'array' THEN p.extra->'regimens' ELSE '[]' END) x " +
            "        JOIN hiv_regimen r ON CAST(r.id AS VARCHAR) = x->>'regimenId' WHERE r.regimen_type_id = 15) " +
            " OR NULLIF(TRIM(p.ipt->>'type'), '') IS NOT NULL) AS hasTpt " +
            "FROM hiv_art_pharmacy p WHERE p.archived = 0 AND p.facility_id = :facilityId " +
            "AND (CAST(:personUuid AS VARCHAR) IS NULL OR p.person_uuid = CAST(:personUuid AS VARCHAR))")
    List<AhdRows.PharmacyDetail> pharmacyDetails(@Param("facilityId") Long facilityId, @Param("personUuid") String personUuid);

    // Chronic Care form: TB screening outcome, TB treatment, and any TPT decision
    // (eligibility answered, started, currently on, or completed).
    @Query(nativeQuery = true, value = "SELECT o.uuid AS uuid, o.person_uuid AS personUuid, o.date_of_observation AS observationDate, " +
            "NULLIF(TRIM(o.data->'tbIptScreening'->>'status'), '') AS tbStatus, " +
            "NULLIF(TRIM(o.data->'tbIptScreening'->>'tbTreatment'), '') AS tbTreatment, " +
            "COALESCE(NULLIF(TRIM(o.data->'tptMonitoring'->>'dateTptStarted'), ''), " +
            "         CASE WHEN o.data->'tptMonitoring'->>'currentlyOnTpt' ILIKE 'yes' THEN 'Currently on TPT' END, " +
            "         CASE WHEN o.data->'tptMonitoring'->>'everCompletedTpt' ILIKE 'yes' THEN 'TPT completed' END, " +
            "         CASE WHEN NULLIF(TRIM(o.data->'tptMonitoring'->>'eligibilityTpt'), '') IS NOT NULL " +
            "              THEN 'TPT eligibility: ' || TRIM(o.data->'tptMonitoring'->>'eligibilityTpt') END, " +
            "         CASE WHEN NULLIF(TRIM(o.data->'tbIptScreening'->>'eligibleForTPT'), '') IS NOT NULL " +
            "              THEN 'Eligible for TPT: ' || TRIM(o.data->'tbIptScreening'->>'eligibleForTPT') END) AS tptDecision " +
            "FROM hiv_observation o WHERE o.archived = 0 AND o.facility_id = :facilityId AND o.type = 'Chronic Care' " +
            "AND (CAST(:personUuid AS VARCHAR) IS NULL OR o.person_uuid = CAST(:personUuid AS VARCHAR))")
    List<AhdRows.ChronicCare> chronicCare(@Param("facilityId") Long facilityId, @Param("personUuid") String personUuid);
}
