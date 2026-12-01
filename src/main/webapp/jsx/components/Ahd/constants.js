import React from "react";
import { FaCheckCircle, FaMinusCircle, FaQuestionCircle } from "react-icons/fa";

// Labels and colours for the AHD screens. Layout, cards and tables reuse the CBS styles
// (../Cbs/common and cbs.css) so both tabs look the same.

export const CRITERIA = [
  { code: "SEL-01", title: "Recently on ART", dateLabel: "ART start date" },
  { code: "SEL-02", title: "Children Under Five", dateLabel: "Last clinical contact" },
  { code: "SEL-03", title: "Unsuppressed Post-EAC", dateLabel: "Post-EAC VL sample date" },
  { code: "SEL-04", title: "Persistent Low-Level Viraemia", dateLabel: "Latest VL sample date" },
  { code: "SEL-05", title: "Restarted on ART", dateLabel: "ART restart date" },
];
export const criterionByCode = (code) => CRITERIA.find((c) => c.code === code);

const CRITERION_STATE = {
  QUALIFIES: { label: "Qualifies", color: "#2e7d32", Icon: FaCheckCircle },
  DOES_NOT_QUALIFY: { label: "Does Not Qualify", color: "#6c757d", Icon: FaMinusCircle },
  UNABLE_TO_ASSESS: { label: "Unable to Assess", color: "#ed6c02", Icon: FaQuestionCircle },
};
export const CriterionPill = ({ outcome }) => {
  const s = CRITERION_STATE[outcome] || CRITERION_STATE.UNABLE_TO_ASSESS;
  return (
    <span className="cbs-pill" style={{ color: s.color, borderColor: s.color }}>
      <s.Icon size={12} aria-hidden="true" /> {s.label}
    </span>
  );
};

export const CLASSIFICATION = {
  YES: { label: "AHD Yes", color: "#c62828" },
  NO: { label: "AHD No", color: "#2e7d32" },
  UNABLE_TO_DETERMINE: { label: "Unable to Determine", color: "#1565c0" },
};
export const ClassificationBadge = ({ value }) => {
  const c = CLASSIFICATION[value];
  return c ? <span className="cbs-badge" style={{ backgroundColor: c.color }}>{c.label}</span> : <span className="text-muted">-</span>;
};

export const ACTION_STATUS = {
  PENDING: ["Pending", "#c62828"],
  IN_PROGRESS: ["In Progress", "#ed6c02"],
  PENDING_VERIFICATION: ["Pending Verification", "#0277bd"],
  ESCALATED: ["Escalated", "#6a1b9a"],
  COMPLETED: ["Completed", "#2e7d32"],
  NO_LONGER_APPLICABLE: ["No Longer Applicable", "#6c757d"],
  CLOSED_EXCEPTION: ["Closed by Approved Exception", "#6c757d"],
};
export const FINDING_STATUS = {
  OPEN: ["Open", "#c62828"],
  ASSIGNED: ["Assigned", "#ed6c02"],
  UNDER_REVIEW: ["Under Review", "#ed6c02"],
  ACTION_PENDING: ["Action Pending", "#ed6c02"],
  ESCALATED: ["Escalated", "#6a1b9a"],
  PENDING_REVALIDATION: ["Pending Revalidation", "#0277bd"],
  RESOLVED: ["Resolved", "#2e7d32"],
  CLOSED_EXCEPTION: ["Closed by Approved Exception", "#6c757d"],
};
export const ACTION_CLOSED = ["COMPLETED", "NO_LONGER_APPLICABLE", "CLOSED_EXCEPTION"];
export const FINDING_CLOSED = ["RESOLVED", "CLOSED_EXCEPTION"];

export const statusLabel = (type, status) => {
  const map = type === "ACTION" ? ACTION_STATUS : FINDING_STATUS;
  return (map[status] || [status])[0];
};
export const StatusBadge = ({ type, status }) => {
  const map = type === "ACTION" ? ACTION_STATUS : FINDING_STATUS;
  const [label, color] = map[status] || [status, "#6c757d"];
  return <span className="cbs-badge" style={{ backgroundColor: color }}>{label}</span>;
};

const PRIORITY = { Urgent: "#c62828", High: "#c62828", Medium: "#ed6c02", Routine: "#0277bd", Low: "#0277bd" };
export const PriorityBadge = ({ value }) =>
  value ? <span className="cbs-badge" style={{ backgroundColor: PRIORITY[value] || "#6c757d" }}>{value}</span> : null;

// Rule evaluation outcomes (FR-CA-02)
export const EVALUATION = {
  ACTION_REQUIRED: ["Action Required", "#c62828"],
  COMPLETED: ["Completed", "#2e7d32"],
  NOT_APPLICABLE: ["Not Applicable", "#6c757d"],
  REQUIRES_VERIFICATION: ["Requires Verification", "#1565c0"],
};

export const ESCALATION_LEVELS = [
  "Facility supervisor",
  "LGA / State Program team",
  "Program authority",
];

export const HISTORY_LABEL = {
  CREATED: "Identified by the data refresh",
  ASSIGNED: "Assigned",
  REASSIGNED: "Reassigned",
  FOLLOW_UP: "Follow-up recorded",
  COMPLETION_RECORDED: "Completion recorded",
  VERIFIED: "Completion verified",
  VERIFICATION_FAILED: "Verification: evidence not found",
  AUTO_COMPLETED: "Completed (evidence found by data refresh)",
  NO_LONGER_APPLICABLE: "No longer applicable",
  REOPENED: "Reopened",
  ESCALATED: "Escalated",
  CLOSED_BY_EXCEPTION: "Closed by approved exception",
  REVIEW_STARTED: "Review started",
  CORRECTION_RECORDED: "Correction recorded",
  CLARIFICATION_RECORDED: "Clarification recorded (correction pending)",
  REVALIDATED: "Revalidated",
  AUTO_RESOLVED: "Resolved by data refresh",
};

export const parseJson = (text) => {
  if (!text) return null;
  if (typeof text === "object") return text;
  try {
    return JSON.parse(text);
  } catch (e) {
    return null;
  }
};
export const prettyKey = (k) => k.replace(/([A-Z])/g, " $1").replace(/^./, (c) => c.toUpperCase());
export const showValue = (v) => (Array.isArray(v) ? v.join(", ") : v === true ? "Yes" : v === false ? "No" : String(v));
