package org.lamisplus.modules.dqr.service.ahd;

import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment.ActionResult;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment.Classification;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment.Criterion;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment.FindingResult;
import org.lamisplus.modules.dqr.domain.ahd.AhdRule;
import org.lamisplus.modules.dqr.domain.ahd.AhdSettings;
import org.lamisplus.modules.dqr.domain.ahd.AhdSource;
import org.lamisplus.modules.dqr.domain.cbs.CbsEvent;
import org.lamisplus.modules.dqr.domain.cbs.CbsEventType;
import org.lamisplus.modules.dqr.domain.cbs.CbsStatus;
import org.lamisplus.modules.dqr.domain.cbs.PatientSource;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.lamisplus.modules.dqr.domain.ahd.AhdStatus.*;

/**
 * Works out one client's AHD assessment: the five monitoring criteria, the AHD classification,
 * the data quality findings and the clinical action rules. Pure logic on an AhdSource, so the
 * facility refresh, the client screen and revalidation all give the same answer (FR-NAV-03).
 *
 * Ground rules from the spec, applied throughout:
 * - a missing record is never read as a negative result or as missed care;
 * - when the evidence can't settle a question the outcome is Unable to Assess / Unable to
 *   Determine / Requires Verification, never a guess;
 * - criteria, classification and actions are evaluated separately.
 */
@Service
public class AhdEngine {

    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd MMM yyyy");
    // viral_load_indication "Confirmation (3-6 months after intense adherence counselling)"
    private static final int INDICATION_POST_EAC = 302;
    // the viral load checks (AHD-DQ-04/06) look at the results the criteria actually read
    private static final int VL_CHECKED = 3;
    private static final Set<CbsEventType> ART_HISTORY = EnumSet.of(CbsEventType.ART_INITIATION, CbsEventType.TRANSFER_IN,
            CbsEventType.TRANSFER_OUT, CbsEventType.TREATMENT_INTERRUPTION, CbsEventType.RETURN_TO_CARE, CbsEventType.DEATH,
            CbsEventType.REGIMEN_SWITCH);

    /** Working state for one evaluation. */
    private static class Ctx {
        AhdSource s;
        PatientSource p;
        LocalDate asOf;
        AhdSettings cfg;
        AhdAssessment a;
        List<PatientSource.LabTest> viralLoads;
        List<LocalDate> eacDates;
        // set by the classification so CA-03A can use the same CD4
        AhdSource.Cd4Reading cd4;
        String cd4State;
    }

    private static final String CD4_BELOW = "BELOW";
    private static final String CD4_EQUAL = "EQUAL";
    private static final String CD4_AT_LEAST = "AT_LEAST";

    public AhdAssessment assess(AhdSource s, LocalDate asOf, AhdSettings cfg) {
        Ctx c = new Ctx();
        c.s = s;
        c.p = s.getPatient();
        c.asOf = asOf;
        c.cfg = cfg;
        c.a = new AhdAssessment();
        AhdAssessment a = c.a;
        a.setPersonUuid(c.p.getPersonUuid());
        a.setAsOfDate(asOf);
        a.setAgeYears(c.p.getDateOfBirth() == null || c.p.getDateOfBirth().isAfter(asOf) ? null
                : Period.between(c.p.getDateOfBirth(), asOf).getYears());
        a.setTreatmentStatus(s.getCbs().getTreatmentStatus() == null ? CbsStatus.UNABLE : s.getCbs().getTreatmentStatus().getStatus());
        for (CbsEvent e : s.getCbs().getEvents()) {
            if (e.getType() == CbsEventType.ART_INITIATION && a.getArtStartDate() == null) {
                a.setArtStartDate(e.getEventDate());
            }
            if (e.getType() == CbsEventType.RETURN_TO_CARE && e.getEventDate() != null && !e.getEventDate().isAfter(asOf)) {
                a.setRestartDate(e.getEventDate());
            }
            if (ART_HISTORY.contains(e.getType())) {
                a.getArtHistory().add(e);
            }
        }
        // only resulted tests: an order with a blank result is still pending, not an unreadable result
        c.viralLoads = c.p.getViralLoads().stream()
                .filter(v -> v.getRawResult() != null && !v.getRawResult().trim().isEmpty())
                .filter(v -> v.getEventDate() == null || !v.getEventDate().isAfter(asOf))
                .sorted(Comparator.comparing(PatientSource.LabTest::getEventDate, Comparator.nullsFirst(Comparator.naturalOrder())))
                .collect(Collectors.toList());
        c.eacDates = c.p.getEacSessions().stream().map(PatientSource.DatedRecord::getDate)
                .filter(d -> d != null && !d.isAfter(asOf)).sorted().collect(Collectors.toList());

        a.getCriteria().add(recentlyOnArt(c));
        a.getCriteria().add(underFive(c));
        a.getCriteria().add(unsuppressedPostEac(c));
        a.getCriteria().add(lowLevelViraemia(c));
        a.getCriteria().add(restarted(c));
        a.setClassification(classify(c));
        dataQuality(c);
        if (a.qualifies()) {
            actions(c);
        }
        evidence(c);
        return a;
    }

    // Monitoring criteria (SEL-01 to SEL-05)

    private Criterion recentlyOnArt(Ctx c) {
        Criterion r = criterion(AhdRule.SEL_01);
        String status = c.a.getTreatmentStatus();
        r.put("treatmentStatus", status).put("artStartDate", c.a.getArtStartDate());
        if (CbsStatus.UNABLE.equals(status)) {
            return outcome(r, UNABLE_TO_ASSESS, "The treatment status can't be determined from the records");
        }
        if (!CbsStatus.ACTIVE.equals(status)) {
            return outcome(r, DOES_NOT_QUALIFY, "Not active on ART (" + status + ")");
        }
        if (c.a.getArtStartDate() == null) {
            return outcome(r, UNABLE_TO_ASSESS, "Active on ART but no ART start date is recorded");
        }
        LocalDate from = c.asOf.minusMonths(c.cfg.getRecentArtMonths());
        if (!c.a.getArtStartDate().isBefore(from)) {
            r.setEvidenceDate(c.a.getArtStartDate());
            return outcome(r, QUALIFIES, "Active on ART; ART started " + fmt(c.a.getArtStartDate())
                    + " (within " + c.cfg.getRecentArtMonths() + " months)");
        }
        return outcome(r, DOES_NOT_QUALIFY, "ART started " + fmt(c.a.getArtStartDate()) + ", more than "
                + c.cfg.getRecentArtMonths() + " months ago");
    }

    private Criterion underFive(Ctx c) {
        Criterion r = criterion(AhdRule.SEL_02);
        r.put("dateOfBirth", c.p.getDateOfBirth()).put("ageYears", c.a.getAgeYears());
        if (c.a.getAgeYears() == null) {
            return outcome(r, UNABLE_TO_ASSESS, c.p.getDateOfBirth() == null ? "Date of birth is missing" : "Date of birth is in the future");
        }
        String status = c.a.getTreatmentStatus();
        if (CbsStatus.DECEASED.equals(status) || CbsStatus.TRANSFERRED_OUT.equals(status)) {
            return outcome(r, DOES_NOT_QUALIFY, "No longer in care at this facility (" + status + ")");
        }
        if (c.a.getAgeYears() < c.cfg.getUnderFiveYears()) {
            LocalDate contact = lastContact(c);
            r.setEvidenceDate(contact != null ? contact : c.p.getDateOfBirth());
            return outcome(r, QUALIFIES, "Aged " + c.a.getAgeYears() + " year(s)");
        }
        return outcome(r, DOES_NOT_QUALIFY, "Aged " + c.a.getAgeYears() + " years");
    }

    private Criterion unsuppressedPostEac(Ctx c) {
        Criterion r = criterion(AhdRule.SEL_03);
        String status = c.a.getTreatmentStatus();
        if (!CbsStatus.ACTIVE.equals(status)) {
            return outcome(r, CbsStatus.UNABLE.equals(status) ? UNABLE_TO_ASSESS : DOES_NOT_QUALIFY,
                    CbsStatus.UNABLE.equals(status) ? "The treatment status can't be determined" : "Not active on ART (" + status + ")");
        }
        PatientSource.LabTest latest = latestVl(c);
        if (latest == null) {
            return outcome(r, UNABLE_TO_ASSESS, "No viral load result is recorded");
        }
        r.put("latestViralLoad", latest.getRawResult()).put("latestSampleDate", latest.getSampleDate());
        if (latest.getCopies() == null) {
            return outcome(r, UNABLE_TO_ASSESS, "The latest viral load result can't be read (" + latest.getRawResult() + ")");
        }
        if (latest.getEventDate() == null) {
            return outcome(r, UNABLE_TO_ASSESS, "The latest viral load has no sample or result date");
        }
        double thr = c.cfg.getVlUnsuppressedCopies();
        if (latest.getCopies() < thr) {
            return outcome(r, DOES_NOT_QUALIFY, "Latest viral load " + num(latest.getCopies()) + " copies/mL is below " + num(thr));
        }
        PatientSource.LabTest first = c.viralLoads.stream()
                .filter(v -> v != latest && v.getEventDate() != null && v.getEventDate().isBefore(latest.getEventDate())
                        && v.getCopies() != null && v.getCopies() >= thr)
                .reduce((x, y) -> y).orElse(null);
        if (first == null) {
            return outcome(r, DOES_NOT_QUALIFY, "Unsuppressed (" + num(latest.getCopies()) + "), but there is no earlier unsuppressed "
                    + "result, so this is not a post-EAC result");
        }
        LocalDate repeatSample = latest.getEventDate();
        long before = c.eacDates.stream().filter(d -> d.isAfter(first.getEventDate()) && d.isBefore(repeatSample)).count();
        long onOrAfter = c.eacDates.stream().filter(d -> !d.isBefore(repeatSample)).count();
        r.put("firstUnsuppressedResult", first.getRawResult()).put("firstUnsuppressedDate", first.getEventDate())
                .put("eacSessionsBetween", before);
        if (before >= c.cfg.getEacMinSessions()) {
            r.setEvidenceDate(repeatSample);
            return outcome(r, QUALIFIES, num(first.getCopies()) + " copies/mL on " + fmt(first.getEventDate()) + ", " + before
                    + " EAC sessions, then " + num(latest.getCopies()) + " copies/mL on " + fmt(repeatSample));
        }
        boolean markedPostEac = latest.getIndication() != null && latest.getIndication() == INDICATION_POST_EAC;
        if (markedPostEac && onOrAfter > 0) {
            // T12: an inconsistent sequence can't establish the criterion; AHD-DQ-05 flags it
            return outcome(r, UNABLE_TO_ASSESS, "The repeat viral load is marked post-EAC but was sampled before the last EAC session");
        }
        return outcome(r, DOES_NOT_QUALIFY, "Only " + before + " EAC session(s) recorded between the first unsuppressed result and the "
                + "repeat test (" + c.cfg.getEacMinSessions() + " needed)");
    }

    private Criterion lowLevelViraemia(Ctx c) {
        Criterion r = criterion(AhdRule.SEL_04);
        String status = c.a.getTreatmentStatus();
        if (!CbsStatus.ACTIVE.equals(status)) {
            return outcome(r, CbsStatus.UNABLE.equals(status) ? UNABLE_TO_ASSESS : DOES_NOT_QUALIFY,
                    CbsStatus.UNABLE.equals(status) ? "The treatment status can't be determined" : "Not active on ART (" + status + ")");
        }
        PatientSource.LabTest latest = latestVl(c);
        if (latest == null) {
            return outcome(r, UNABLE_TO_ASSESS, "No viral load result is recorded");
        }
        if (latest.getCopies() == null || latest.getEventDate() == null) {
            return outcome(r, UNABLE_TO_ASSESS, "The latest viral load can't be read or has no date");
        }
        r.put("latestViralLoad", latest.getRawResult()).put("latestSampleDate", latest.getEventDate());
        if (!lowLevel(latest.getCopies(), c.cfg)) {
            return outcome(r, DOES_NOT_QUALIFY, "Latest viral load " + num(latest.getCopies()) + " copies/mL is not between "
                    + num(c.cfg.getLlvMinCopies()) + " and " + num(c.cfg.getLlvMaxCopies()));
        }
        int i = c.viralLoads.indexOf(latest);
        PatientSource.LabTest previous = i > 0 ? c.viralLoads.get(i - 1) : null;
        if (previous == null) {
            return outcome(r, DOES_NOT_QUALIFY, "Only one low-level result so far");
        }
        if (previous.getCopies() == null || previous.getEventDate() == null) {
            return outcome(r, UNABLE_TO_ASSESS, "The previous viral load can't be read or has no date");
        }
        r.put("previousViralLoad", previous.getRawResult()).put("previousSampleDate", previous.getEventDate());
        if (!lowLevel(previous.getCopies(), c.cfg)) {
            return outcome(r, DOES_NOT_QUALIFY, "The previous result (" + num(previous.getCopies()) + " copies/mL) was not low-level");
        }
        long gap = ChronoUnit.DAYS.between(previous.getEventDate(), latest.getEventDate());
        r.put("daysApart", gap);
        if (gap < c.cfg.getLlvMinGapDays()) {
            return outcome(r, DOES_NOT_QUALIFY, "The two low-level results are only " + gap + " days apart ("
                    + c.cfg.getLlvMinGapDays() + " needed)");
        }
        r.setEvidenceDate(latest.getEventDate());
        return outcome(r, QUALIFIES, num(previous.getCopies()) + " copies/mL on " + fmt(previous.getEventDate()) + " and "
                + num(latest.getCopies()) + " copies/mL on " + fmt(latest.getEventDate()));
    }

    private Criterion restarted(Ctx c) {
        Criterion r = criterion(AhdRule.SEL_05);
        String status = c.a.getTreatmentStatus();
        r.put("restartDate", c.a.getRestartDate());
        if (!CbsStatus.ACTIVE.equals(status)) {
            return outcome(r, CbsStatus.UNABLE.equals(status) ? UNABLE_TO_ASSESS : DOES_NOT_QUALIFY,
                    CbsStatus.UNABLE.equals(status) ? "The treatment status can't be determined" : "Not active on ART (" + status + ")");
        }
        if (c.a.getRestartDate() == null) {
            return outcome(r, DOES_NOT_QUALIFY, "No restart after a treatment interruption is recorded");
        }
        LocalDate from = c.asOf.minusMonths(c.cfg.getRestartMonths());
        if (!c.a.getRestartDate().isBefore(from)) {
            r.setEvidenceDate(c.a.getRestartDate());
            return outcome(r, QUALIFIES, "Restarted ART on " + fmt(c.a.getRestartDate()) + " after an interruption");
        }
        return outcome(r, DOES_NOT_QUALIFY, "Last restart was " + fmt(c.a.getRestartDate()) + ", more than "
                + c.cfg.getRestartMonths() + " months ago");
    }

    // AHD classification (CLS-01)

    private Classification classify(Ctx c) {
        Classification k = new Classification();
        Integer age = c.a.getAgeYears();
        k.setAgeYears(age);
        LocalDate windowStart = c.asOf.minusMonths(c.cfg.getCd4WindowMonths());
        c.cd4 = c.s.getCd4Readings().stream()
                .filter(r -> r.getDate() != null && !r.getDate().isAfter(c.asOf) && !r.getDate().isBefore(windowStart))
                .filter(r -> r.getValue() != null && (r.getSemiBelow() == null || c.cfg.isUseSemiQuantitativeCd4()))
                .max(Comparator.comparing(AhdSource.Cd4Reading::getDate)).orElse(null);
        c.cd4State = c.cd4 == null ? null : cd4State(c.cd4, c.cfg.getCd4Threshold());
        AhdSource.StageReading stage = c.s.getStages().stream()
                .filter(r -> r.getDate() != null && !r.getDate().isAfter(c.asOf) && !r.getDate().isBefore(windowStart))
                .max(Comparator.comparing(AhdSource.StageReading::getDate)).orElse(null);
        if (c.cd4 != null) {
            k.setCd4(c.cd4.getRaw());
            k.setCd4Date(c.cd4.getDate());
            k.setCd4Source(c.cd4.getSourceLabel());
        }
        if (stage != null) {
            k.setWhoStage(stage.getStage());
            k.setWhoStageDate(stage.getDate());
            k.setWhoStageSource(stage.getSourceTable());
        }
        String thr = num(c.cfg.getCd4Threshold());

        if (age == null) {
            return result(k, UNABLE_TO_DETERMINE, null, "Date of birth is missing, so the age-based rule can't be applied");
        }
        if (age < c.cfg.getUnderFiveYears()) {
            return result(k, AHD_YES, "Child under " + c.cfg.getUnderFiveYears() + " years (aged " + age + ")", null);
        }
        if (CD4_BELOW.equals(c.cd4State)) {
            return result(k, AHD_YES, "CD4 below " + thr + " (" + c.cd4.getRaw() + " on " + fmt(c.cd4.getDate()) + ")", null);
        }
        if (stage != null && stage.getStage() >= 3) {
            return result(k, AHD_YES, "WHO stage " + stage.getStage() + " (" + fmt(stage.getDate()) + ")", null);
        }
        String cd4State = c.cd4State;
        if (CD4_EQUAL.equals(cd4State)) {
            if (AHD_YES.equals(c.cfg.getCd4EqualThresholdRule())) {
                return result(k, AHD_YES, "CD4 exactly " + thr + " counted as AHD (" + fmt(c.cd4.getDate()) + ")", null);
            }
            if (!AHD_NO.equals(c.cfg.getCd4EqualThresholdRule())) {
                return result(k, UNABLE_TO_DETERMINE, null, "CD4 is exactly " + thr + "; the rule for this boundary is not yet approved");
            }
            cd4State = CD4_AT_LEAST;
        }
        if (CD4_AT_LEAST.equals(cd4State) && stage != null) {
            return result(k, AHD_NO, "CD4 " + c.cd4.getRaw() + " (" + fmt(c.cd4.getDate()) + ") and WHO stage " + stage.getStage(), null);
        }
        List<String> missing = new ArrayList<>();
        if (c.cd4 == null) {
            missing.add("no CD4 result in the last " + c.cfg.getCd4WindowMonths() + " months");
        } else if (cd4State == null) {
            missing.add("the CD4 result (" + c.cd4.getRaw() + ") can't be compared with " + thr);
        }
        if (stage == null) {
            missing.add("no WHO stage in the last " + c.cfg.getCd4WindowMonths() + " months");
        }
        return result(k, UNABLE_TO_DETERMINE, null, capitalise(String.join("; ", missing)));
    }

    private static String cd4State(AhdSource.Cd4Reading r, double thr) {
        if (Boolean.TRUE.equals(r.getSemiBelow())) {
            // "<200": below the threshold only if the cut-off is not above it
            return r.getValue() <= thr ? CD4_BELOW : null;
        }
        if (Boolean.FALSE.equals(r.getSemiBelow())) {
            return r.getValue() >= thr ? CD4_AT_LEAST : null;
        }
        if (r.getValue() < thr) {
            return CD4_BELOW;
        }
        return r.getValue() == thr ? CD4_EQUAL : CD4_AT_LEAST;
    }

    // Data quality (AHD-DQ-01 to 08)

    /**
     * Findings are raised for monitored clients. For clients who don't qualify, only the problems
     * that stop a criterion from being assessed are raised (unreadable latest viral load, post-EAC
     * chronology, missing ART start), so the reviewer can see why the client is not on the list.
     */
    private void dataQuality(Ctx c) {
        boolean monitored = c.a.qualifies();
        boolean adultRule = c.a.getAgeYears() == null || c.a.getAgeYears() >= c.cfg.getUnderFiveYears();
        String person = c.p.getPersonUuid();

        if (monitored && adultRule && c.cd4 == null) {
            finding(c, AhdRule.DQ_01, "CD4 result", "No CD4 result in the last " + c.cfg.getCd4WindowMonths()
                    + " months, so AHD can't be classified", null, null, null, key(person, AhdRule.DQ_01))
                    .put("windowMonths", c.cfg.getCd4WindowMonths());
        }
        if (monitored) {
            for (AhdSource.Cd4Reading r : c.s.getCd4Readings()) {
                if (r.getDate() == null && r.getRaw() != null) {
                    finding(c, AhdRule.DQ_02, "CD4 sample/result date", "CD4 result " + r.getRaw() + " (" + r.getSourceLabel()
                            + ") has no date", r.getSourceTable(), r.getUuid(), null, key(person, AhdRule.DQ_02, r.getUuid()))
                            .put("recordedValue", r.getRaw());
                }
            }
        }
        if (monitored && adultRule && c.a.getClassification().getWhoStage() == null) {
            finding(c, AhdRule.DQ_03, "WHO clinical stage", "No WHO clinical stage in the last " + c.cfg.getCd4WindowMonths() + " months",
                    null, null, null, key(person, AhdRule.DQ_03));
        }

        List<PatientSource.LabTest> recent = c.viralLoads.subList(Math.max(0, c.viralLoads.size() - VL_CHECKED), c.viralLoads.size());
        PatientSource.LabTest latest = latestVl(c);
        LocalDate today = LocalDate.now();
        // for clients not on the list, only a problem that stops SEL-03/04 being assessed is raised
        boolean vlBlocked = blockedByViralLoad(c.a.criterion(AhdRule.SEL_03)) || blockedByViralLoad(c.a.criterion(AhdRule.SEL_04));
        for (PatientSource.LabTest v : recent) {
            if (!monitored && !(v == latest && vlBlocked)) {
                continue;
            }
            if (v.getRawResult() != null && v.getSampleDate() == null) {
                vlFinding(c, v, "sample-missing", "Viral load result " + v.getRawResult() + " has no sample collection date");
            } else if (v.getSampleDate() != null && v.getResultDate() != null && v.getSampleDate().isAfter(v.getResultDate())) {
                vlFinding(c, v, "sample-after-result", "Viral load sample date " + fmt(v.getSampleDate())
                        + " is after the result date " + fmt(v.getResultDate()));
            } else if (v.getSampleDate() != null && v.getSampleDate().isAfter(today)) {
                vlFinding(c, v, "future", "Viral load sample date " + fmt(v.getSampleDate()) + " is in the future");
            }
            if (v.getRawResult() != null && v.getCopies() == null) {
                finding(c, AhdRule.DQ_06, "Viral load result", "Viral load result \"" + v.getRawResult() + "\" can't be read as copies/mL",
                        "laboratory_result", v.getUuid(), v.getEventDate(), key(person, AhdRule.DQ_06, v.getUuid()))
                        .put("recordedValue", v.getRawResult());
            }
        }

        Criterion postEac = c.a.criterion(AhdRule.SEL_03);
        if (UNABLE_TO_ASSESS.equals(postEac.getOutcome()) && postEac.getReason().contains("before the last EAC session") && latest != null) {
            LocalDate lastEac = c.eacDates.isEmpty() ? null : c.eacDates.get(c.eacDates.size() - 1);
            finding(c, AhdRule.DQ_05, "Post-EAC viral load sample date", "Post-EAC viral load sampled " + fmt(latest.getEventDate())
                            + " but the last EAC session is dated " + fmt(lastEac), "laboratory_result", latest.getUuid(),
                    latest.getEventDate(), key(person, AhdRule.DQ_05, latest.getUuid()))
                    .put("sampleDate", latest.getEventDate()).put("lastEacSession", lastEac);
        }

        boolean active = CbsStatus.ACTIVE.equals(c.a.getTreatmentStatus());
        if (active && c.a.getArtStartDate() == null && !c.p.getRefills().isEmpty()) {
            finding(c, AhdRule.DQ_07, "ART start date", "ARV refills are recorded but there is no ART start date",
                    "hiv_enrollment_commencement", null, null, key(person, AhdRule.DQ_07, "missing"))
                    .put("refills", c.p.getRefills().size());
        } else if (monitored && c.a.getArtStartDate() != null && c.a.getRestartDate() != null
                && c.a.getArtStartDate().isAfter(c.a.getRestartDate())) {
            finding(c, AhdRule.DQ_07, "ART start date", "ART start date " + fmt(c.a.getArtStartDate()) + " is after the restart on "
                    + fmt(c.a.getRestartDate()), "hiv_enrollment_commencement", null, c.a.getArtStartDate(),
                    key(person, AhdRule.DQ_07, "after-restart"))
                    .put("artStartDate", c.a.getArtStartDate()).put("restartDate", c.a.getRestartDate());
        }

        if (monitored) {
            for (AhdSource.TestResult t : c.s.getTests()) {
                if (t.getRaw() != null && t.getResult() == null && (t.getDate() == null || !t.getDate().isAfter(c.asOf))) {
                    finding(c, AhdRule.DQ_08, t.getTestName() + " result", t.getTestName() + " result \"" + t.getRaw()
                                    + "\" is not a recognised Positive/Negative result", "laboratory_result", t.getUuid(), t.getDate(),
                            key(person, AhdRule.DQ_08, t.getUuid()))
                            .put("recordedValue", t.getRaw());
                }
            }
        }
    }

    private void vlFinding(Ctx c, PatientSource.LabTest v, String kind, String text) {
        finding(c, AhdRule.DQ_04, "Viral load sample date", text, "laboratory_result", v.getUuid(), v.getEventDate(),
                key(c.p.getPersonUuid(), AhdRule.DQ_04, v.getUuid(), kind))
                .put("sampleDate", v.getSampleDate()).put("resultDate", v.getResultDate()).put("result", v.getRawResult());
    }

    // Clinical actions (decision matrix rules switched on in AhdRule)

    private void actions(Ctx c) {
        AhdAssessment a = c.a;
        String person = c.p.getPersonUuid();
        List<LocalDate> visits = c.p.getClinicVisits().stream().map(PatientSource.DatedRecord::getDate)
                .filter(d -> d != null && !d.isAfter(c.asOf)).sorted().collect(Collectors.toList());

        // CA-01A: unsuppressed post-EAC result needs a clinician review
        if (a.qualifiesFor(AhdRule.SEL_03)) {
            PatientSource.LabTest vl = latestVl(c);
            LocalDate resultDate = vl.getResultDate() != null ? vl.getResultDate() : vl.getEventDate();
            ActionResult r = action(AhdRule.CA_01A, key(person, AhdRule.CA_01A, vl.getUuid()), "laboratory_result", vl.getUuid());
            r.put("postEacResult", vl.getRawResult()).put("sampleDate", vl.getEventDate()).put("resultDate", resultDate);
            completedByVisit(c, r, visits, resultDate, "post-EAC viral load result");
        } else {
            notApplicable(c, AhdRule.CA_01A, "Client does not qualify under Unsuppressed Post-EAC");
        }

        // CA-01C: persistent low-level viraemia needs a trend/adherence review
        if (a.qualifiesFor(AhdRule.SEL_04)) {
            PatientSource.LabTest vl = latestVl(c);
            LocalDate resultDate = vl.getResultDate() != null ? vl.getResultDate() : vl.getEventDate();
            ActionResult r = action(AhdRule.CA_01C, key(person, AhdRule.CA_01C, vl.getUuid()), "laboratory_result", vl.getUuid());
            r.put("latestResult", vl.getRawResult()).put("resultDate", resultDate);
            completedByVisit(c, r, visits, resultDate, "second low-level result");
        } else {
            notApplicable(c, AhdRule.CA_01C, "Client does not qualify under Persistent Low-Level Viraemia");
        }

        // CA-01D: a clinic visit is expected within N days of an ART restart; the restart itself is not the action
        if (a.qualifiesFor(AhdRule.SEL_05)) {
            LocalDate restart = a.getRestartDate();
            LocalDate due = restart.plusDays(c.cfg.getPostRestartVisitDays());
            ActionResult r = action(AhdRule.CA_01D, key(person, AhdRule.CA_01D, restart.toString()), "hiv_art_pharmacy", null);
            r.put("restartDate", restart).put("visitDueBy", due);
            LocalDate visit = visits.stream().filter(d -> !d.isBefore(restart)).findFirst().orElse(null);
            if (visit != null) {
                done(c, r, COMPLETED, "Clinic visit on " + fmt(visit) + " after the restart", restart);
            } else if (!due.isBefore(c.asOf)) {
                done(c, r, NOT_APPLICABLE, "Not due yet: a clinic visit is expected by " + fmt(due), restart);
            } else {
                done(c, r, ACTION_REQUIRED, "No clinic visit since the ART restart on " + fmt(restart) + " (expected by " + fmt(due) + ")", restart);
            }
        } else {
            notApplicable(c, AhdRule.CA_01D, "Client does not qualify under Restarted on ART");
        }

        // CA-02A: TB screening at the latest clinic visit
        AhdSource.TbScreen lastVisit = c.s.getTbScreens().stream()
                .filter(t -> "hiv_art_clinical".equals(t.getSourceTable()) && t.getDate() != null && !t.getDate().isAfter(c.asOf))
                .max(Comparator.comparing(AhdSource.TbScreen::getDate)).orElse(null);
        if (lastVisit == null) {
            ActionResult r = action(AhdRule.CA_02A, key(person, AhdRule.CA_02A, "no-visit"), null, null);
            done(c, r, REQUIRES_VERIFICATION, "No clinic visit is recorded, so TB screening can't be checked", null);
        } else {
            ActionResult r = action(AhdRule.CA_02A, key(person, AhdRule.CA_02A, lastVisit.getDate().toString()), "hiv_art_clinical", lastVisit.getUuid());
            r.put("visitDate", lastVisit.getDate());
            AhdSource.TbScreen screen = c.s.getTbScreens().stream()
                    .filter(t -> t.getOutcome() != null && lastVisit.getDate().equals(t.getDate())).findFirst().orElse(null);
            if (screen != null) {
                r.put("outcome", screen.getOutcome());
                done(c, r, COMPLETED, "TB screening recorded at the " + fmt(lastVisit.getDate()) + " visit: " + screen.getOutcome(), lastVisit.getDate());
            } else {
                done(c, r, ACTION_REQUIRED, "The clinic visit on " + fmt(lastVisit.getDate()) + " has no TB screening outcome", lastVisit.getDate());
            }
        }

        // CA-03A: CrAg screening for AHD clients with a low CD4 who are old enough (T18)
        Classification k = a.getClassification();
        if (!AHD_YES.equals(k.getOutcome())) {
            notApplicable(c, AhdRule.CA_03A, AHD_NO.equals(k.getOutcome()) ? "Not AHD" : "AHD classification can't be determined");
        } else if (a.getAgeYears() < c.cfg.getCragMinAge()) {
            notApplicable(c, AhdRule.CA_03A, "Aged " + a.getAgeYears() + "; routine CrAg screening starts at " + c.cfg.getCragMinAge());
        } else if (!CD4_BELOW.equals(c.cd4State)) {
            notApplicable(c, AhdRule.CA_03A, "CrAg screening uses a CD4 below " + num(c.cfg.getCd4Threshold()) + "; AHD here is from WHO stage");
        } else {
            LocalDate cd4Date = c.cd4.getDate();
            ActionResult r = action(AhdRule.CA_03A, key(person, AhdRule.CA_03A, cd4Date.toString()), c.cd4.getSourceTable(), c.cd4.getUuid());
            r.put("cd4", c.cd4.getRaw()).put("cd4Date", cd4Date);
            AhdSource.TestResult crag = c.s.getTests().stream()
                    .filter(t -> t.isCrag() && t.getResult() != null && t.getDate() != null && !t.getDate().isBefore(cd4Date)
                            && !t.getDate().isAfter(c.asOf))
                    .findFirst().orElse(null);
            if (crag != null) {
                done(c, r, COMPLETED, crag.getTestName() + " " + crag.getRaw() + " on " + fmt(crag.getDate()), cd4Date);
            } else {
                done(c, r, ACTION_REQUIRED, "CD4 " + c.cd4.getRaw() + " on " + fmt(cd4Date) + " and no CrAg result since", cd4Date);
            }
        }

        // CA-03B: a positive CrAg needs urgent clinical evaluation (FR-CA-14)
        AhdSource.TestResult positive = c.s.getTests().stream()
                .filter(t -> t.isCrag() && "POSITIVE".equals(t.getResult()) && t.getDate() != null && !t.getDate().isAfter(c.asOf))
                .max(Comparator.comparing(AhdSource.TestResult::getDate)).orElse(null);
        if (positive == null) {
            notApplicable(c, AhdRule.CA_03B, "No positive CrAg result");
        } else {
            LocalDate resultDate = positive.getResultDate() != null ? positive.getResultDate() : positive.getDate();
            ActionResult r = action(AhdRule.CA_03B, key(person, AhdRule.CA_03B, positive.getUuid()), "laboratory_result", positive.getUuid());
            r.put("test", positive.getTestName()).put("result", positive.getRaw()).put("resultDate", resultDate);
            completedByVisit(c, r, visits, resultDate, "positive CrAg result");
        }

        // CA-04A: cotrimoxazole prophylaxis decision for AHD clients
        if (!AHD_YES.equals(k.getOutcome())) {
            if (UNABLE_TO_DETERMINE.equals(k.getOutcome())) {
                ActionResult r = action(AhdRule.CA_04A, key(person, AhdRule.CA_04A, "unclassified"), null, null);
                done(c, r, REQUIRES_VERIFICATION, "AHD classification can't be determined: " + k.getReason(), null);
            } else {
                notApplicable(c, AhdRule.CA_04A, "Not AHD");
            }
        } else {
            LocalDate since = c.asOf.minusMonths(c.cfg.getCtxLookbackMonths());
            AhdSource.Dated lastCtx = c.s.getCtxDispensed().stream().filter(d -> d.getDate() != null && !d.getDate().isAfter(c.asOf))
                    .max(Comparator.comparing(AhdSource.Dated::getDate)).orElse(null);
            String period = lastCtx == null ? "never" : lastCtx.getDate().toString();
            ActionResult r = action(AhdRule.CA_04A, key(person, AhdRule.CA_04A, period), "hiv_art_pharmacy", lastCtx == null ? null : lastCtx.getUuid());
            r.put("lastCotrimoxazole", lastCtx == null ? null : lastCtx.getDate());
            if (lastCtx != null && !lastCtx.getDate().isBefore(since)) {
                done(c, r, COMPLETED, "Cotrimoxazole dispensed on " + fmt(lastCtx.getDate()), lastCtx.getDate());
            } else {
                done(c, r, ACTION_REQUIRED, lastCtx == null ? "AHD and no cotrimoxazole ever dispensed"
                        : "AHD and no cotrimoxazole dispensed since " + fmt(lastCtx.getDate()), classificationDate(k, c.asOf));
            }
        }

        // CA-04B: TPT eligibility decision (active TB excluded first)
        AhdSource.Dated onTbTreatment = c.s.getTbTreatment().stream()
                .filter(d -> d.getDate() != null && !d.getDate().isAfter(c.asOf) && !d.getDate().isBefore(c.asOf.minusMonths(12)))
                .max(Comparator.comparing(AhdSource.Dated::getDate)).orElse(null);
        if (onTbTreatment != null) {
            notApplicable(c, AhdRule.CA_04B, "On TB treatment (" + fmt(onTbTreatment.getDate()) + "); TPT is not assessed");
        } else {
            ActionResult r = action(AhdRule.CA_04B, key(person, AhdRule.CA_04B), null, null);
            AhdSource.Dated tpt = c.s.getTptRecords().stream().filter(d -> d.getDate() == null || !d.getDate().isAfter(c.asOf))
                    .max(Comparator.comparing(AhdSource.Dated::getDate, Comparator.nullsFirst(Comparator.naturalOrder()))).orElse(null);
            if (tpt != null) {
                r.setSourceTable(tpt.getSourceTable());
                r.setSourceRecord(tpt.getUuid());
                done(c, r, COMPLETED, tpt.getDescription() + (tpt.getDate() == null ? "" : " (" + fmt(tpt.getDate()) + ")"), tpt.getDate());
            } else {
                done(c, r, ACTION_REQUIRED, "No TPT eligibility decision, start or completion is recorded", firstQualifyingDate(a, c.asOf));
            }
        }

        // CA-06E: missed appointment needs a follow-up contact
        AhdSource.Appointment appt = c.s.getAppointments().stream()
                .filter(x -> x.getAppointmentDate() != null && x.getSetOn() != null && !x.getSetOn().isAfter(c.asOf))
                .max(Comparator.comparing(AhdSource.Appointment::getAppointmentDate)).orElse(null);
        if (appt == null) {
            notApplicable(c, AhdRule.CA_06E, "No appointment is recorded");
        } else {
            LocalDate missedBy = appt.getAppointmentDate().plusDays(c.cfg.getMissedAppointmentDays());
            LocalDate contact = contactOnOrAfter(c, appt.getAppointmentDate());
            ActionResult r = action(AhdRule.CA_06E, key(person, AhdRule.CA_06E, appt.getAppointmentDate().toString()),
                    appt.getSourceTable(), appt.getUuid());
            r.put("appointmentDate", appt.getAppointmentDate());
            if (contact != null) {
                done(c, r, COMPLETED, "Seen or contacted on " + fmt(contact) + " after the appointment of " + fmt(appt.getAppointmentDate()),
                        appt.getAppointmentDate());
            } else if (!missedBy.isBefore(c.asOf)) {
                done(c, r, NOT_APPLICABLE, "Appointment " + fmt(appt.getAppointmentDate()) + " is not " + c.cfg.getMissedAppointmentDays()
                        + " days overdue", appt.getAppointmentDate());
            } else {
                done(c, r, ACTION_REQUIRED, "Missed the appointment of " + fmt(appt.getAppointmentDate()) + " and no visit or tracking since",
                        appt.getAppointmentDate());
            }
        }
    }

    /** Completed by a clinic visit on or after the given result date (a result alone never completes a review). */
    private void completedByVisit(Ctx c, ActionResult r, List<LocalDate> visits, LocalDate since, String what) {
        LocalDate visit = since == null ? null : visits.stream().filter(d -> !d.isBefore(since)).findFirst().orElse(null);
        if (since == null) {
            done(c, r, REQUIRES_VERIFICATION, "The " + what + " has no date", null);
        } else if (visit != null) {
            done(c, r, COMPLETED, "Clinic visit on " + fmt(visit) + " after the " + what, since);
        } else {
            done(c, r, ACTION_REQUIRED, "No clinic visit since the " + what + " of " + fmt(since), since);
        }
    }

    private void notApplicable(Ctx c, AhdRule rule, String reason) {
        ActionResult r = action(rule, null, null, null);
        done(c, r, NOT_APPLICABLE, reason, null);
    }

    private ActionResult action(AhdRule rule, String dedupKey, String table, String record) {
        ActionResult r = new ActionResult();
        r.setRule(rule);
        r.setDedupKey(dedupKey);
        r.setSourceTable(table);
        r.setSourceRecord(record);
        return r;
    }

    private void done(Ctx c, ActionResult r, String outcome, String reason, LocalDate triggerDate) {
        r.setOutcome(outcome);
        r.setReason(reason);
        r.setTriggerDate(triggerDate);
        c.a.getActions().add(r);
    }

    // Clinical Evidence tab

    private void evidence(Ctx c) {
        AhdAssessment a = c.a;
        for (PatientSource.LabTest v : c.viralLoads) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("uuid", v.getUuid());
            m.put("sampleDate", v.getSampleDate());
            m.put("resultDate", v.getResultDate());
            m.put("result", v.getRawResult());
            m.put("copies", v.getCopies());
            m.put("postEac", v.getIndication() != null && v.getIndication() == INDICATION_POST_EAC);
            a.getViralLoads().add(m);
        }
        a.getCd4Readings().addAll(sortedDesc(c.s.getCd4Readings().stream(), AhdSource.Cd4Reading::getDate));
        a.getStages().addAll(sortedDesc(c.s.getStages().stream(), AhdSource.StageReading::getDate));
        a.getTests().addAll(sortedDesc(c.s.getTests().stream(), AhdSource.TestResult::getDate));
        a.getTbScreens().addAll(sortedDesc(c.s.getTbScreens().stream().filter(t -> t.getOutcome() != null), AhdSource.TbScreen::getDate)
                .stream().limit(10).collect(Collectors.toList()));
        a.getPreventiveTherapy().addAll(sortedDesc(Stream.concat(c.s.getCtxDispensed().stream(), c.s.getTptRecords().stream()),
                AhdSource.Dated::getDate).stream().limit(20).collect(Collectors.toList()));
        a.setEacSessions(c.eacDates.size());
    }

    // helpers

    private static Criterion criterion(AhdRule rule) {
        Criterion r = new Criterion();
        r.setRuleCode(rule.getCode());
        r.setRuleVersion(rule.getVersion());
        r.setTitle(rule.getTitle());
        return r;
    }

    private static Criterion outcome(Criterion r, String outcome, String reason) {
        r.setOutcome(outcome);
        r.setReason(reason);
        return r;
    }

    private static Classification result(Classification k, String outcome, String basis, String reason) {
        k.setOutcome(outcome);
        k.setBasis(basis);
        k.setReason(reason);
        return k;
    }

    private FindingResult finding(Ctx c, AhdRule rule, String field, String description, String table, String record,
                                  LocalDate eventDate, String dedupKey) {
        FindingResult f = new FindingResult();
        f.setRule(rule);
        f.setAffectedField(field);
        f.setDescription(description);
        f.setSourceTable(table);
        f.setSourceRecord(record);
        f.setEventDate(eventDate);
        f.setDedupKey(dedupKey);
        c.a.getFindings().add(f);
        return f;
    }

    // rule version is part of the key so a changed rule starts its own findings, as CBS does
    private static String key(String person, AhdRule rule, String... parts) {
        StringBuilder b = new StringBuilder(person).append('|').append(rule.getCode()).append("|v").append(rule.getVersion());
        Arrays.stream(parts).filter(Objects::nonNull).forEach(p -> b.append('|').append(p));
        return b.toString();
    }

    private static boolean blockedByViralLoad(Criterion c) {
        return UNABLE_TO_ASSESS.equals(c.getOutcome()) && c.getReason().contains("viral load");
    }

    private static PatientSource.LabTest latestVl(Ctx c) {
        return c.viralLoads.isEmpty() ? null : c.viralLoads.get(c.viralLoads.size() - 1);
    }

    private static boolean lowLevel(double copies, AhdSettings cfg) {
        return copies >= cfg.getLlvMinCopies() && copies <= cfg.getLlvMaxCopies();
    }

    private static LocalDate lastContact(Ctx c) {
        return Stream.of(
                c.p.getClinicVisits().stream().map(PatientSource.DatedRecord::getDate),
                c.p.getRefills().stream().map(PatientSource.Refill::getVisitDate),
                c.viralLoads.stream().map(PatientSource.LabTest::getEventDate))
                .flatMap(x -> x).filter(d -> d != null && !d.isAfter(c.asOf)).max(Comparator.naturalOrder()).orElse(null);
    }

    private static LocalDate contactOnOrAfter(Ctx c, LocalDate from) {
        return Stream.of(
                c.p.getClinicVisits().stream().map(PatientSource.DatedRecord::getDate),
                c.p.getRefills().stream().map(PatientSource.Refill::getVisitDate),
                c.p.getTrackings().stream().map(PatientSource.PatientTracking::getTrackingDate))
                .flatMap(x -> x).filter(d -> d != null && !d.isBefore(from) && !d.isAfter(c.asOf)).min(Comparator.naturalOrder()).orElse(null);
    }

    private static LocalDate classificationDate(Classification k, LocalDate fallback) {
        if (k.getCd4Date() != null) {
            return k.getCd4Date();
        }
        return k.getWhoStageDate() != null ? k.getWhoStageDate() : fallback;
    }

    private static LocalDate firstQualifyingDate(AhdAssessment a, LocalDate fallback) {
        return a.getCriteria().stream().filter(x -> QUALIFIES.equals(x.getOutcome()) && x.getEvidenceDate() != null)
                .map(Criterion::getEvidenceDate).min(Comparator.naturalOrder()).orElse(fallback);
    }

    private static <T> List<T> sortedDesc(Stream<T> items, java.util.function.Function<T, LocalDate> date) {
        return items.sorted(Comparator.comparing(date, Comparator.nullsLast(Comparator.reverseOrder()))).collect(Collectors.toList());
    }

    static String fmt(LocalDate d) {
        return d == null ? "unknown date" : d.format(DISPLAY);
    }

    private static String num(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
