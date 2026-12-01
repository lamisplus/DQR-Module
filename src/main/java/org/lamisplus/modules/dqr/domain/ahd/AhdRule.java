package org.lamisplus.modules.dqr.domain.ahd;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The AHD rule catalogue (spec: "approved, version-controlled rule catalogue").
 * Bump a rule's version when its logic changes; the version is stored on every finding and action.
 *
 * Rules marked active = false are listed on the rules screen as "awaiting approval" and never run.
 * They are the remaining CA rules from the decision matrix that need a "clinician review" record
 * LAMISPlus doesn't capture yet. Thresholds live in ahd_setting.
 */
@Getter
@RequiredArgsConstructor
public enum AhdRule {
    // Selection criteria (Table 6, SEL-01 to SEL-05)
    SEL_01("SEL-01", 1, Type.CRITERION, "Recently on ART", null, true,
            "Active on ART and ART started within the configured months (default 6)"),
    SEL_02("SEL-02", 1, Type.CRITERION, "Children Under Five", null, true,
            "Child below 5 years in HIV care (not dead or transferred out)"),
    SEL_03("SEL-03", 1, Type.CRITERION, "Unsuppressed Post-EAC", null, true,
            "Unsuppressed viral load, then at least 3 EAC sessions, then a repeat viral load (sampled after the last session) still unsuppressed"),
    SEL_04("SEL-04", 1, Type.CRITERION, "Persistent Low-Level Viraemia", null, true,
            "Two consecutive viral loads between 50 and 999 copies/mL, sampled at least 90 days apart"),
    SEL_05("SEL-05", 1, Type.CRITERION, "Restarted on ART", null, true,
            "Returned to treatment after an interruption, with the restart within the configured months (default 6)"),

    // Classification
    CLS_01("CLS-01", 1, Type.CLASSIFICATION, "AHD classification", null, true,
            "Under 5 years: AHD. 5 years and above: AHD when CD4 is below 200 or WHO stage is 3 or 4; not AHD when CD4 is 200 or above and WHO stage is 1 or 2"),

    // Data quality (DQ-01 missing evidence, DQ-02 invalid/conflicting, DQ-03 VL sequence)
    DQ_01("AHD-DQ-01", 1, Type.DATA_QUALITY, "No recent CD4 result", "Missing required evidence", true,
            "A monitored client aged 5 or above has no CD4 result within the CD4 window, so AHD can't be classified"),
    DQ_02("AHD-DQ-02", 1, Type.DATA_QUALITY, "CD4 result without a date", "Missing required evidence", true,
            "A CD4 result has no sample or result date"),
    DQ_03("AHD-DQ-03", 1, Type.DATA_QUALITY, "No WHO clinical stage", "Missing required evidence", true,
            "A monitored client has no WHO clinical stage recorded within the window"),
    DQ_04("AHD-DQ-04", 1, Type.DATA_QUALITY, "Viral load sample date problem", "Invalid or conflicting evidence", true,
            "A viral load result has no sample date, a sample date after the result date, or a date in the future"),
    DQ_05("AHD-DQ-05", 1, Type.DATA_QUALITY, "Post-EAC viral load taken before EAC ended", "VL sequence and linkage", true,
            "A repeat (post-EAC) viral load was sampled before the last EAC session, so the post-EAC criterion can't be established"),
    DQ_06("AHD-DQ-06", 1, Type.DATA_QUALITY, "Unreadable viral load result", "Invalid or conflicting evidence", true,
            "A viral load result is not a number or a recognised undetectable value"),
    DQ_07("AHD-DQ-07", 1, Type.DATA_QUALITY, "ART start date missing or after restart", "Invalid or conflicting evidence", true,
            "A client with ARV refills has no ART start date, or the ART start date is after the restart date"),
    DQ_08("AHD-DQ-08", 1, Type.DATA_QUALITY, "AHD test result in a format that can't be read", "Invalid or conflicting evidence", true,
            "A CrAg, TB-LAM or GeneXpert result is not Positive/Negative (for example a CD4 value typed into a CrAg result)"),

    // Clinical actions switched on for the first release (decision matrix, Table 8)
    CA_01A("CA-01A", 1, Type.ACTION, "Review Unsuppressed Viral Load", "Routine", true,
            "Client qualifies under Unsuppressed Post-EAC and no clinic visit is recorded on or after the post-EAC result"),
    CA_01C("CA-01C", 1, Type.ACTION, "Review Persistent Low-Level Viraemia", "Routine", true,
            "Client qualifies under Persistent Low-Level Viraemia and no clinic visit is recorded after the second result"),
    CA_01D("CA-01D", 1, Type.ACTION, "Post-Restart ART Follow-up Due", "Routine", true,
            "Client restarted ART and no clinic visit followed within the configured days (default 28)"),
    CA_02A("CA-02A", 1, Type.ACTION, "Complete TB Screening", "Routine", true,
            "Monitored client whose most recent clinic visit has no TB screening outcome"),
    CA_03A("CA-03A", 1, Type.ACTION, "Perform CrAg Screening", "Routine", true,
            "AHD Yes, aged 10 or above, CD4 below 200 and no CrAg result since that CD4"),
    CA_03B("CA-03B", 1, Type.ACTION, "Evaluate Positive CrAg Result", "Urgent", true,
            "Positive CrAg result with no clinic visit after it"),
    CA_04A("CA-04A", 1, Type.ACTION, "Cotrimoxazole Prophylaxis Decision Required", "Routine", true,
            "AHD Yes and no cotrimoxazole dispensed within the configured months (default 3)"),
    CA_04B("CA-04B", 1, Type.ACTION, "Assess TPT Eligibility", "Routine", true,
            "Monitored client with no TPT start, completion or eligibility decision recorded, and not on TB treatment"),
    CA_06E("CA-06E", 1, Type.ACTION, "Follow-up Contact Required", "Routine", true,
            "A clinic or pharmacy appointment was missed by the configured days (default 28) with no visit or tracking after it"),

    // Proposed in the decision matrix but not switched on: no structured completion evidence yet
    CA_01B("CA-01B", 1, Type.ACTION, "Evaluate Possible Treatment Failure", "Routine", false, "Awaiting clinical approval and a clinician-review record"),
    CA_01E("CA-01E", 1, Type.ACTION, "Review ART Management with OI", "Routine", false, "Awaiting clinical approval and a clinician-review record"),
    CA_02B("CA-02B", 1, Type.ACTION, "Evaluate Presumptive TB", "Routine", false, "Awaiting clinical approval and a clinician-review record"),
    CA_02C("CA-02C", 1, Type.ACTION, "Complete Indicated TB Investigation", "Routine", false, "Awaiting clinical approval"),
    CA_02D("CA-02D", 1, Type.ACTION, "Review TB Investigation Result", "Routine", false, "Awaiting clinical approval and a clinician-review record"),
    CA_03C("CA-03C", 1, Type.ACTION, "Complete Indicated Meningitis Investigation", "Urgent", false, "Awaiting clinical approval"),
    CA_03D("CA-03D", 1, Type.ACTION, "Document Cryptococcal Management Decision", "Urgent", false, "Awaiting clinical approval"),
    CA_03E("CA-03E", 1, Type.ACTION, "Cryptococcal Treatment Follow-up Due", "Routine", false, "Awaiting clinical approval"),
    CA_04C("CA-04C", 1, Type.ACTION, "TPT Initiation Decision Required", "Routine", false, "Awaiting clinical approval"),
    CA_04D("CA-04D", 1, Type.ACTION, "TPT Follow-up Due", "Routine", false, "Awaiting clinical approval"),
    CA_05A("CA-05A", 1, Type.ACTION, "Evaluate Suspected Opportunistic Infection", "Routine", false, "Awaiting clinical approval"),
    CA_05B("CA-05B", 1, Type.ACTION, "Complete OI Investigation/Referral", "Routine", false, "Awaiting clinical approval"),
    CA_05C("CA-05C", 1, Type.ACTION, "OI Treatment Review Due", "Routine", false, "Awaiting clinical approval"),
    CA_06A("CA-06A", 1, Type.ACTION, "AHD Adherence Support Due", "Routine", false, "Awaiting clinical approval"),
    CA_06B("CA-06B", 1, Type.ACTION, "AHD Clinical Follow-up Due", "Routine", false, "Awaiting clinical approval"),
    CA_06C("CA-06C", 1, Type.ACTION, "Paediatric Nutritional Assessment Due", "Routine", false, "Awaiting clinical approval"),
    CA_06D("CA-06D", 1, Type.ACTION, "Paediatric Nutritional Intervention Follow-up", "Routine", false, "Awaiting clinical approval");

    public enum Type { CRITERION, CLASSIFICATION, DATA_QUALITY, ACTION }

    private final String code;
    private final int version;
    private final Type type;
    private final String title;
    // DQ rules: the DQ group; actions: the priority (Urgent / Routine)
    private final String group;
    private final boolean active;
    private final String description;

    public static AhdRule byCode(String code) {
        for (AhdRule r : values()) {
            if (r.code.equals(code)) {
                return r;
            }
        }
        return null;
    }
}
