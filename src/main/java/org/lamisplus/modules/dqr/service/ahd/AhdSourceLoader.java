package org.lamisplus.modules.dqr.service.ahd;

import lombok.RequiredArgsConstructor;
import org.lamisplus.modules.dqr.domain.ahd.AhdSource;
import org.lamisplus.modules.dqr.domain.ahd.projection.AhdRows;
import org.lamisplus.modules.dqr.domain.cbs.CbsSettings;
import org.lamisplus.modules.dqr.domain.cbs.PatientSource;
import org.lamisplus.modules.dqr.repository.ahd.AhdClinicalRepository;
import org.lamisplus.modules.dqr.service.cbs.CbsEngine;
import org.lamisplus.modules.dqr.service.cbs.CbsSettingsService;
import org.lamisplus.modules.dqr.service.cbs.CbsSourceLoader;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds an AhdSource per client. The HIV records and the CBS assessment (treatment status,
 * ART start, restarts) come from the CBS loader and engine so both tabs agree; the extra AHD
 * records come from AhdClinicalRepository. Read-only.
 */
@Service
@RequiredArgsConstructor
public class AhdSourceLoader {

    private static final Pattern NUMBER = Pattern.compile("([0-9]+(\\.[0-9]+)?)");
    // "STAGE III", "Stage 3", "CLINICAL_STAGE_STAGE_IV", "WHO_STAGING_CRITERIA_STAGE_1"
    private static final Pattern STAGE = Pattern.compile("STAGE[ _]*(IV|III|II|I|[1-4])\\b");

    private final CbsSourceLoader cbsLoader;
    private final CbsEngine cbsEngine;
    private final CbsSettingsService cbsSettings;
    private final AhdClinicalRepository clinical;

    public Map<String, AhdSource> loadFacility(Long facilityId, LocalDate asOf) {
        return build(facilityId, null, cbsLoader.loadFacility(facilityId), asOf);
    }

    /** One client, or null when the client does not belong to the facility. */
    public AhdSource loadClient(Long facilityId, String personUuid, LocalDate asOf) {
        PatientSource p = cbsLoader.loadPatient(facilityId, personUuid);
        if (p == null) {
            return null;
        }
        return build(facilityId, personUuid, Collections.singletonMap(personUuid, p), asOf).get(personUuid);
    }

    private Map<String, AhdSource> build(Long facilityId, String personUuid, Map<String, PatientSource> patients, LocalDate asOf) {
        CbsSettings cbsCfg = cbsSettings.current();
        Map<String, AhdSource> out = new LinkedHashMap<>();
        for (PatientSource p : patients.values()) {
            AhdSource s = new AhdSource();
            s.setPatient(p);
            s.setCbs(cbsEngine.assess(p, asOf, asOf, cbsCfg));
            for (PatientSource.LabTest t : p.getCd4Tests()) {
                s.getCd4Readings().add(cd4(t.getUuid(), "laboratory_result", "Laboratory",
                        t.getSampleDate() != null ? t.getSampleDate() : t.getResultDate(), t.getRawResult()));
            }
            for (PatientSource.Commencement c : p.getCommencements()) {
                if (c.getCd4AtStart() != null) {
                    s.getCd4Readings().add(cd4(c.getUuid(), "hiv_enrollment_commencement", "ART commencement", c.getDate(), c.getCd4AtStart()));
                }
                Integer stage = stage(c.getClinicalStage());
                if (stage != null) {
                    s.getStages().add(new AhdSource.StageReading(c.getUuid(), "hiv_enrollment_commencement", c.getDate(),
                            c.getClinicalStage(), stage));
                }
            }
            out.put(p.getPersonUuid(), s);
        }
        if (out.isEmpty()) {
            return out;
        }

        each(out, clinical.clinicDetails(facilityId, personUuid), AhdRows.ClinicDetail::getPersonUuid, (s, r) -> {
            LocalDate d = date(r.getVisitDate());
            if (r.getCd4() != null) {
                s.getCd4Readings().add(cd4(r.getUuid(), "hiv_art_clinical", "Clinic visit", d, r.getCd4()));
            }
            Integer stage = stage(r.getWhoStage());
            if (stage != null) {
                s.getStages().add(new AhdSource.StageReading(r.getUuid(), "hiv_art_clinical", d, r.getWhoStage(), stage));
            }
            s.getTbScreens().add(new AhdSource.TbScreen(r.getUuid(), "hiv_art_clinical", d, r.getTbStatus()));
            if (r.getTbStatus() != null) {
                String tb = r.getTbStatus().toLowerCase();
                if (tb.contains("tpt") || tb.contains("inh")) {
                    s.getTptRecords().add(new AhdSource.Dated(r.getUuid(), "hiv_art_clinical", d, r.getTbStatus()));
                }
                if (tb.contains("tb treatment")) {
                    s.getTbTreatment().add(new AhdSource.Dated(r.getUuid(), "hiv_art_clinical", d, r.getTbStatus()));
                }
            }
            if (r.getNextAppointment() != null) {
                s.getAppointments().add(new AhdSource.Appointment(r.getUuid(), "hiv_art_clinical", d, date(r.getNextAppointment())));
            }
        });
        each(out, clinical.labResults(facilityId, personUuid), AhdRows.LabResult::getPersonUuid, (s, r) ->
                s.getTests().add(new AhdSource.TestResult(r.getUuid(), r.getTestName(), date(r.getSampleDate()),
                        date(r.getResultDate()), blankToNull(r.getResultReported()), testResult(r.getResultReported()))));
        each(out, clinical.pharmacyDetails(facilityId, personUuid), AhdRows.PharmacyDetail::getPersonUuid, (s, r) -> {
            LocalDate d = date(r.getVisitDate());
            if (Boolean.TRUE.equals(r.getHasCtx())) {
                s.getCtxDispensed().add(new AhdSource.Dated(r.getUuid(), "hiv_art_pharmacy", d, "Cotrimoxazole dispensed"));
            }
            if (Boolean.TRUE.equals(r.getHasTpt())) {
                s.getTptRecords().add(new AhdSource.Dated(r.getUuid(), "hiv_art_pharmacy", d, "TPT dispensed"));
            }
            if (r.getNextAppointment() != null) {
                s.getAppointments().add(new AhdSource.Appointment(r.getUuid(), "hiv_art_pharmacy", d, date(r.getNextAppointment())));
            }
        });
        each(out, clinical.chronicCare(facilityId, personUuid), AhdRows.ChronicCare::getPersonUuid, (s, r) -> {
            LocalDate d = date(r.getObservationDate());
            if (r.getTbStatus() != null) {
                s.getTbScreens().add(new AhdSource.TbScreen(r.getUuid(), "hiv_observation", d, r.getTbStatus()));
            }
            if (r.getTptDecision() != null) {
                s.getTptRecords().add(new AhdSource.Dated(r.getUuid(), "hiv_observation", d, r.getTptDecision()));
            }
            if ("yes".equalsIgnoreCase(r.getTbTreatment())) {
                s.getTbTreatment().add(new AhdSource.Dated(r.getUuid(), "hiv_observation", d, "On TB treatment"));
            }
        });
        return out;
    }

    private static <T> void each(Map<String, AhdSource> sources, Iterable<T> rows, java.util.function.Function<T, String> person,
                                 BiConsumer<AhdSource, T> add) {
        for (T row : rows) {
            AhdSource s = sources.get(person.apply(row));
            if (s != null) {
                add.accept(s, row);
            }
        }
    }

    /**
     * CD4 is typed as a count ("150"), as a Visitect result ("<200", ">=200", ">200"), or as text
     * that isn't a count ("NotDetected", "-", "25%"). Percentages are left unread: the AHD rule
     * uses the absolute count.
     */
    static AhdSource.Cd4Reading cd4(String uuid, String table, String label, LocalDate date, String raw) {
        AhdSource.Cd4Reading r = new AhdSource.Cd4Reading(uuid, table, label, date, blankToNull(raw), null, null);
        if (r.getRaw() == null || r.getRaw().contains("%")) {
            return r;
        }
        String s = r.getRaw().replace(",", "").replace(" ", "");
        Matcher m = NUMBER.matcher(s);
        if (!m.find()) {
            return r;
        }
        r.setValue(Double.valueOf(m.group(1)));
        if (s.startsWith("<")) {
            r.setSemiBelow(true);
        } else if (s.startsWith(">")) {
            r.setSemiBelow(false);
        }
        return r;
    }

    static Integer stage(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher m = STAGE.matcher(raw.toUpperCase());
        if (!m.find()) {
            return null;
        }
        switch (m.group(1)) {
            case "I":
            case "1":
                return 1;
            case "II":
            case "2":
                return 2;
            case "III":
            case "3":
                return 3;
            default:
                return 4;
        }
    }

    /**
     * Lab staff write "Positive", "+", "MTB detected RIF resistance not detected", "MTb Not Detected",
     * "Negative", "-". "Error"/"Invalid" are real lab outcomes, not data errors. Anything else
     * (a CD4 value typed into a CrAg result, say) returns null and is flagged by AHD-DQ-08.
     */
    static String testResult(String raw) {
        String s = blankToNull(raw);
        if (s == null) {
            return null;
        }
        s = s.toLowerCase();
        if (s.startsWith("mtb not detected") || s.startsWith("not detected") || s.contains("negative") || s.equals("-")) {
            return "NEGATIVE";
        }
        if (s.contains("positive") || s.equals("+") || s.startsWith("mtb detected")) {
            return "POSITIVE";
        }
        if (s.contains("error") || s.contains("invalid") || s.contains("indeterminate")) {
            return "INDETERMINATE";
        }
        return null;
    }

    private static LocalDate date(Date d) {
        if (d == null) {
            return null;
        }
        if (d instanceof java.sql.Date) {
            return ((java.sql.Date) d).toLocalDate();
        }
        return new java.sql.Date(d.getTime()).toLocalDate();
    }

    private static String blankToNull(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}
