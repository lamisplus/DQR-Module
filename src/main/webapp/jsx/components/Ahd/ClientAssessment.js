import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import ahdApi, { errorMessage } from "./ahdApi";
import { BackLink, EVENT_LABEL, PRIMARY, SeverityBadge, formatDate, formatDateTime } from "../Cbs/common";
import {
  ACTION_CLOSED,
  ClassificationBadge,
  CriterionPill,
  EVALUATION,
  FINDING_CLOSED,
  HISTORY_LABEL,
  PriorityBadge,
  StatusBadge,
  parseJson,
  prettyKey,
  showValue,
  statusLabel,
} from "./constants";

const TABS = ["assessment", "evidence", "quality", "actions", "followup"];

const banner = (status) => {
  if (status === "Requires Follow-up") return { background: "#fdecea", color: "#c62828" };
  if (status === "Monitored") return { background: "#e8f5e9", color: "#2e7d32" };
  return { background: "#eef2f6", color: "#555" };
};

const Section = ({ title, children }) => (
  <div className="card">
    <div className="card-header cbs-section-header">
      <h5 className="card-title">{title}</h5>
    </div>
    <div className="card-body">{children}</div>
  </div>
);

const Empty = ({ text }) => <div className="text-muted">{text}</div>;

/**
 * Client AHD Alerts & Assessment (US-06 to US-08). The same view serves View Alerts from both
 * client lists and can serve the Patient Dashboard tab: criteria, classification and evidence are
 * worked out live from the clinical records; actions and findings are the stored follow-up records,
 * so their counts match the client lists.
 */
const ClientAssessment = ({ personUuid, onBack, onOpenItem }) => {
  const [data, setData] = useState(null);
  const [tab, setTab] = useState("assessment");

  useEffect(() => {
    setData(null);
    ahdApi
      .client(personUuid)
      .then(setData)
      .catch((e) => toast.error(errorMessage(e, "Could not load the client's AHD assessment.")));
  }, [personUuid]);

  if (!data) return <div className="cbs-empty">Loading client assessment...</div>;

  const a = data.assessment;
  const k = a.classification || {};
  const openFindings = data.findings.filter((i) => !FINDING_CLOSED.includes(i.record.status));
  const openActions = data.actions.filter((i) => !ACTION_CLOSED.includes(i.record.status));
  const label = {
    assessment: "Assessment",
    evidence: "Clinical Evidence",
    quality: <>Data Quality<span className="ahd-count">{data.openFindings}</span></>,
    actions: <>Clinical Actions<span className="ahd-count">{data.openActions}</span></>,
    followup: "Follow-up",
  };

  // every follow-up entry across this client's actions and findings, newest first (AC-12-02)
  const followUps = [
    ...data.actions.flatMap((i) => (i.history || []).map((h) => ({ ...h, item: i.record.actionName, type: "ACTION" }))),
    ...data.findings.flatMap((i) => (i.history || []).map((h) => ({ ...h, item: i.record.affectedField, type: "FINDING" }))),
  ].sort((x, y) => (x.performedAt < y.performedAt ? 1 : -1));

  return (
    <>
      <BackLink onClick={onBack} label="Back" />
      <h4 style={{ color: PRIMARY }}>Client AHD Alerts & Assessment</h4>

      <div className="cbs-patient-header" style={{ alignItems: "center" }}>
        <div><div className="item-label">Client ID</div><div className="item-value">{data.patientId || "-"}</div></div>
        <div><div className="item-label">Hospital number</div><div className="item-value">{data.hospitalNumber || "-"}</div></div>
        <div><div className="item-label">Sex</div><div className="item-value">{data.sex || "-"}</div></div>
        <div><div className="item-label">Age</div><div className="item-value">{data.ageYears != null ? `${data.ageYears} years` : "Unknown"}</div></div>
        <div><div className="item-label">Facility</div><div className="item-value">{data.facilityName}</div></div>
        <div><div className="item-label">Treatment status</div><div className="item-value">{data.treatmentStatus}</div></div>
        <div className="ahd-status-banner" style={banner(data.monitoringStatus)}>
          <div style={{ fontSize: 12, fontWeight: "normal" }}>AHD Monitoring Status</div>
          {data.monitoringStatus}
        </div>
      </div>

      <div className="ahd-subtabs" role="tablist">
        {TABS.map((t) => (
          <button key={t} type="button" role="tab" aria-selected={tab === t} className={tab === t ? "active" : ""} onClick={() => setTab(t)}>
            {label[t]}
          </button>
        ))}
      </div>

      {tab === "assessment" && (
        <>
          <div className="ahd-two-col">
            <Section title="AHD Criteria Assessment">
              <table className="ahd-table">
                <thead><tr><th>AHD criterion</th><th>Assessment status</th><th>Reason</th></tr></thead>
                <tbody>
                  {a.criteria.map((c) => (
                    <tr key={c.ruleCode}>
                      <td><strong>{c.title}</strong><div className="text-muted">{c.ruleCode} v{c.ruleVersion}</div></td>
                      <td><CriterionPill outcome={c.outcome} /></td>
                      <td>{c.reason}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </Section>
            <Section title="Assessment Summary">
              <table className="cbs-kv">
                <tbody>
                  <tr><td>AHD status</td><td><ClassificationBadge value={k.outcome} /></td></tr>
                  <tr><td>{k.outcome === "UNABLE_TO_DETERMINE" ? "Missing or unresolved" : "Assessment basis"}</td><td>{k.basis || k.reason}</td></tr>
                  <tr><td>Age</td><td>{k.ageYears != null ? `${k.ageYears} years` : "Date of birth missing"}</td></tr>
                  <tr><td>Latest CD4 (in window)</td><td>{k.cd4 ? `${k.cd4} on ${formatDate(k.cd4Date)} (${k.cd4Source})` : "Not available"}</td></tr>
                  <tr><td>WHO clinical stage</td><td>{k.whoStage ? `Stage ${k.whoStage} on ${formatDate(k.whoStageDate)}` : "Not available"}</td></tr>
                  <tr><td>ART start date</td><td>{formatDate(data.artStartDate)}</td></tr>
                  <tr><td>Last ART restart</td><td>{formatDate(data.restartDate)}</td></tr>
                  <tr><td>Rule</td><td>{k.ruleCode} v{k.ruleVersion}</td></tr>
                  <tr><td>Assessed</td><td>{formatDateTime(data.assessedAt)} (live from the clinical records)</td></tr>
                </tbody>
              </table>
            </Section>
          </div>
          <div className="ahd-two-col">
            <div className="cbs-side-card issue">
              <h6>Data Quality Issues ({openFindings.length})</h6>
              <div className="body">
                {openFindings.length === 0 && <Empty text="No unresolved data quality findings under the current rules." />}
                <ul style={{ paddingLeft: 18, marginBottom: 0 }}>
                  {openFindings.map((i) => (
                    <li key={i.record.id}>
                      {i.record.description}{" "}
                      <button type="button" className="cbs-link" onClick={() => onOpenItem("findings", i.record.id)}>View Details</button>
                    </li>
                  ))}
                </ul>
              </div>
            </div>
            <div className="cbs-side-card">
              <h6>Outstanding Clinical Actions ({openActions.length})</h6>
              <div className="body">
                {openActions.length === 0 && (
                  <Empty text={a.criteria.some((c) => c.outcome === "QUALIFIES")
                    ? "No outstanding clinical action identified under the configured rules. This does not mean all care was delivered."
                    : "The client does not meet an AHD monitoring criterion, so no clinical actions are generated."} />
                )}
                <ul style={{ paddingLeft: 18, marginBottom: 0 }}>
                  {openActions.map((i) => (
                    <li key={i.record.id}>
                      <PriorityBadge value={i.record.priority} /> {i.record.actionName} - <StatusBadge type="ACTION" status={i.record.status} />{" "}
                      <button type="button" className="cbs-link" onClick={() => onOpenItem("actions", i.record.id)}>View Details</button>
                    </li>
                  ))}
                </ul>
              </div>
            </div>
          </div>
        </>
      )}

      {tab === "evidence" && (
        <>
          <div className="ahd-two-col">
            <Section title="ART history">
              {a.artHistory.length === 0 && <Empty text="No ART events recorded." />}
              <table className="ahd-table">
                <tbody>
                  {a.artHistory.map((e, i) => (
                    <tr key={i}><td>{formatDate(e.eventDate)}</td><td>{EVENT_LABEL[e.type] || e.type}</td><td className="text-muted">{e.sourceModule} ({e.sourceTable})</td></tr>
                  ))}
                </tbody>
              </table>
            </Section>
            <Section title={`Viral load results (EAC sessions recorded: ${a.eacSessions})`}>
              {a.viralLoads.length === 0 && <Empty text="No viral load result recorded. A missing result is not a negative result." />}
              <table className="ahd-table">
                <thead><tr><th>Sample date</th><th>Result date</th><th>Result</th><th>Post-EAC</th></tr></thead>
                <tbody>
                  {a.viralLoads.slice().reverse().map((v) => (
                    <tr key={v.uuid}>
                      <td>{v.sampleDate ? formatDate(v.sampleDate) : <span className="text-danger">Missing</span>}</td>
                      <td>{formatDate(v.resultDate)}</td>
                      <td>{v.result || "-"}{v.result && v.copies == null ? <span className="text-danger"> (unreadable)</span> : ""}</td>
                      <td>{v.postEac ? "Yes" : ""}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </Section>
          </div>
          <div className="ahd-two-col">
            <Section title="CD4 results">
              {a.cd4Readings.length === 0 && <Empty text="No CD4 result recorded." />}
              <table className="ahd-table">
                <thead><tr><th>Date</th><th>Result</th><th>Source</th></tr></thead>
                <tbody>
                  {a.cd4Readings.map((c, i) => (
                    <tr key={i}><td>{c.date ? formatDate(c.date) : <span className="text-danger">Missing</span>}</td><td>{c.raw}</td><td>{c.sourceLabel}</td></tr>
                  ))}
                </tbody>
              </table>
            </Section>
            <Section title="WHO clinical stage">
              {a.stages.length === 0 && <Empty text="No WHO stage recorded." />}
              <table className="ahd-table">
                <thead><tr><th>Date</th><th>Stage</th><th>Source</th></tr></thead>
                <tbody>
                  {a.stages.slice(0, 10).map((s, i) => (
                    <tr key={i}><td>{formatDate(s.date)}</td><td>Stage {s.stage}</td><td>{s.sourceTable}</td></tr>
                  ))}
                </tbody>
              </table>
            </Section>
          </div>
          <div className="ahd-two-col">
            <Section title="CrAg and TB tests">
              {a.tests.length === 0 && <Empty text="No CrAg, TB-LAM or GeneXpert result recorded." />}
              <table className="ahd-table">
                <thead><tr><th>Date</th><th>Test</th><th>Result</th></tr></thead>
                <tbody>
                  {a.tests.map((t) => (
                    <tr key={t.uuid}><td>{formatDate(t.date)}</td><td>{t.testName}</td><td>{t.raw || "Pending"}{t.raw && !t.result ? <span className="text-danger"> (unrecognised)</span> : ""}</td></tr>
                  ))}
                </tbody>
              </table>
            </Section>
            <Section title="TB screening and preventive therapy">
              <table className="ahd-table">
                <thead><tr><th>Date</th><th>Record</th></tr></thead>
                <tbody>
                  {a.tbScreens.map((t, i) => <tr key={`tb${i}`}><td>{formatDate(t.date)}</td><td>TB screening: {t.outcome}</td></tr>)}
                  {a.preventiveTherapy.map((p, i) => <tr key={`pt${i}`}><td>{formatDate(p.date)}</td><td>{p.description}</td></tr>)}
                </tbody>
              </table>
              {a.tbScreens.length === 0 && a.preventiveTherapy.length === 0 && <Empty text="No TB screening, cotrimoxazole or TPT record." />}
            </Section>
          </div>
        </>
      )}

      {tab === "quality" && (
        <Section title="Data quality findings">
          {data.findings.length === 0 && <Empty text="No data quality findings for this client under the current rules." />}
          <table className="ahd-table">
            <thead>
              <tr><th>ID</th><th>Rule</th><th>Affected field</th><th>Finding</th><th>Severity</th><th>Date identified</th><th>Reviewer</th><th>Status</th><th>Last revalidation</th><th /></tr>
            </thead>
            <tbody>
              {data.findings.map(({ record: f }) => (
                <tr key={f.id}>
                  <td>DQ-{f.id}</td><td>{f.ruleCode} v{f.ruleVersion}</td><td>{f.affectedField}</td><td>{f.description}</td>
                  <td><SeverityBadge severity={f.severity} /></td><td>{formatDate(f.firstDetectedAt)}</td>
                  <td>{f.assignedTo || "Unassigned"}</td><td><StatusBadge type="FINDING" status={f.status} /></td>
                  <td>{f.lastRevalidation || "-"}</td>
                  <td><button type="button" className="cbs-link" onClick={() => onOpenItem("findings", f.id)}>View Finding</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </Section>
      )}

      {tab === "actions" && (
        <>
          <Section title="Clinical actions">
            {data.actions.length === 0 && <Empty text="No clinical actions for this client under the configured rules." />}
            <table className="ahd-table">
              <thead>
                <tr><th>ID</th><th>Action</th><th>Clinical reason</th><th>Priority</th><th>Identified</th><th>Due</th><th>Reviewer</th><th>Status</th><th /></tr>
              </thead>
              <tbody>
                {data.actions.map(({ record: x }) => (
                  <tr key={x.id}>
                    <td>CA-{x.id}</td><td><strong>{x.actionName}</strong><div className="text-muted">{x.ruleCode} v{x.ruleVersion}</div></td>
                    <td>{x.triggerReason}</td><td><PriorityBadge value={x.priority} /></td><td>{formatDate(x.firstDetectedAt)}</td>
                    <td>{formatDate(x.dueDate)}</td><td>{x.assignedTo || "Unassigned"}</td><td><StatusBadge type="ACTION" status={x.status} /></td>
                    <td><button type="button" className="cbs-link" onClick={() => onOpenItem("actions", x.id)}>Open Action</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Section>
          <Section title="Rule evaluations (live)">
            <p className="text-muted">
              Every switched-on clinical action rule, evaluated now. Requires Verification means the evidence can't settle the
              question; it is not counted as an outstanding action.
            </p>
            {a.actions.length === 0 && <Empty text="Clinical action rules are only evaluated for clients who meet an AHD monitoring criterion." />}
            <table className="ahd-table">
              <thead><tr><th>Rule</th><th>Action</th><th>Outcome</th><th>Reason</th><th>Evidence</th></tr></thead>
              <tbody>
                {a.actions.map((r) => {
                  const [text, color] = EVALUATION[r.outcome] || [r.outcome, "#6c757d"];
                  return (
                    <tr key={r.ruleCode}>
                      <td>{r.ruleCode} v{r.ruleVersion}</td><td>{r.title}</td>
                      <td><span className="cbs-badge" style={{ backgroundColor: color }}>{text}</span></td>
                      <td>{r.reason}</td>
                      <td className="text-muted">{Object.keys(r.evidence || {}).map((key) => `${prettyKey(key)}: ${showValue(r.evidence[key])}`).join("; ")}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </Section>
        </>
      )}

      {tab === "followup" && (
        <Section title="Follow-up history">
          {followUps.length === 0 && <Empty text="No follow-up recorded yet." />}
          <ul className="cbs-history">
            {followUps.map((h) => {
              const details = parseJson(h.details) || {};
              return (
                <li key={`${h.type}${h.id}`}>
                  <strong>{h.item}</strong>: {HISTORY_LABEL[h.action] || h.action}
                  {h.toStatus && h.fromStatus !== h.toStatus ? ` (${h.fromStatus ? statusLabel(h.type, h.fromStatus) : "new"} to ${statusLabel(h.type, h.toStatus)})` : ""}
                  {h.note && <div>{h.note}</div>}
                  {details.evidenceReference && <div className="who">Evidence: {details.evidenceReference}</div>}
                  {details.level && <div className="who">Escalated to: {details.level}{details.recipient ? ` (${details.recipient})` : ""}</div>}
                  <div className="who">{h.performedBy} on {formatDateTime(h.performedAt)}</div>
                </li>
              );
            })}
          </ul>
        </Section>
      )}
    </>
  );
};

export default ClientAssessment;
