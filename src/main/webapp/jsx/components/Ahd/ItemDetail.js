import React, { useCallback, useEffect, useState } from "react";
import moment from "moment";
import { Input, Label } from "reactstrap";
import { Button } from "semantic-ui-react";
import { toast } from "react-toastify";
import ahdApi, { errorMessage } from "./ahdApi";
import { ACCENT, BackLink, PRIMARY, SeverityBadge, formatDate, formatDateTime } from "../Cbs/common";
import {
  ACTION_CLOSED,
  ESCALATION_LEVELS,
  FINDING_CLOSED,
  HISTORY_LABEL,
  PriorityBadge,
  StatusBadge,
  parseJson,
  prettyKey,
  showValue,
  statusLabel,
} from "./constants";

const ActionButton = ({ children, ...props }) => (
  <Button style={{ backgroundColor: ACCENT, color: "#fff", marginTop: 6 }} {...props}>
    {children}
  </Button>
);

const today = () => moment().format("YYYY-MM-DD");
const BLANK = { assignee: "", note: "", actionDate: today(), evidence: "", nextFollowUp: "", level: "", recipient: "", escalateNote: "", exception: "" };

/**
 * One clinical action (type "actions") or DQ finding (type "findings") with its evidence, history
 * and the follow-up steps the user is allowed to take (AC-11-03, AC-12-01, US-14).
 */
const ItemDetail = ({ type, id, permissions, onBack, onOpenClient, onChanged }) => {
  const [data, setData] = useState(null);
  const [users, setUsers] = useState([]);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState(BLANK);
  const isAction = type === "actions";
  const kind = isAction ? "ACTION" : "FINDING";

  const load = useCallback(() => {
    ahdApi
      .item(type, id)
      .then(setData)
      .catch((e) => toast.error(errorMessage(e, "Could not load this item.")));
  }, [type, id]);

  useEffect(load, [load]);
  useEffect(() => {
    if (permissions && permissions.manage) ahdApi.users().then(setUsers).catch(() => setUsers([]));
  }, [permissions]);

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value });

  // Every step returns the updated item, so the page redraws from the server's answer
  const run = (action, body, message) => {
    setSaving(true);
    ahdApi
      .itemAction(type, id, action, body)
      .then((d) => {
        setData(d);
        setForm({ ...BLANK, actionDate: today() });
        toast.success(message);
        if (onChanged) onChanged();
      })
      .catch((e) => toast.error(errorMessage(e)))
      .finally(() => setSaving(false));
  };

  if (!data) return <div className="cbs-empty">Loading...</div>;

  const record = isAction ? data.action : data.finding;
  const perms = permissions || {};
  const closed = (isAction ? ACTION_CLOSED : FINDING_CLOSED).includes(record.status);
  const canManage = perms.manage && !closed;
  const evidence = parseJson(record.evidence) || {};
  const followUp = (completed) => ({
    note: form.note, actionDate: form.actionDate, evidenceReference: form.evidence, nextFollowUp: form.nextFollowUp || null, completed,
  });

  return (
    <>
      <BackLink onClick={onBack} label="Back" />
      <h4 style={{ color: PRIMARY }}>
        {isAction ? `Clinical action CA-${record.id}: ${record.actionName}` : `Data quality finding DQ-${record.id}`}{" "}
        <StatusBadge type={kind} status={record.status} />{" "}
        {data.overdue && <span className="cbs-badge" style={{ backgroundColor: "#c62828" }}>Overdue</span>}
      </h4>

      <div className="cbs-tracker-grid">
        <div>
          <div className="card">
            <div className="card-header cbs-section-header">
              <h5 className="card-title">{isAction ? "Action, clinical reason and evidence" : "Finding and evidence"}</h5>
            </div>
            <div className="card-body">
              <p style={{ fontSize: 15 }}>{isAction ? record.triggerReason : record.description}</p>
              <table className="cbs-kv">
                <tbody>
                  <tr><td>Client ID</td><td>
                    <button type="button" className="cbs-link" onClick={() => onOpenClient(data.personUuid)}>{data.patientId || "View client"}</button>
                    {data.hospitalNumber ? ` (hospital no. ${data.hospitalNumber})` : ""}
                  </td></tr>
                  <tr><td>AHD criterion</td><td>{data.criteriaLabel || "Not qualifying (blocking data problem)"}</td></tr>
                  <tr><td>Rule</td><td>{record.ruleCode} version {record.ruleVersion}{data.ruleDescription ? ` - ${data.ruleDescription}` : ""}</td></tr>
                  {isAction ? (
                    <tr><td>Priority</td><td><PriorityBadge value={record.priority} /></td></tr>
                  ) : (
                    <>
                      <tr><td>Affected field</td><td>{record.affectedField}</td></tr>
                      <tr><td>DQ group</td><td>{record.category}</td></tr>
                      <tr><td>Severity</td><td><SeverityBadge severity={record.severity} /></td></tr>
                    </>
                  )}
                  <tr><td>Source record</td><td>{record.sourceTable || "-"}{record.sourceRecord ? ` (${record.sourceRecord})` : ""}</td></tr>
                  <tr><td>Date identified</td><td>{formatDateTime(record.firstDetectedAt)}</td></tr>
                  <tr><td>Last confirmed by a refresh</td><td>{formatDateTime(record.lastDetectedAt)}</td></tr>
                  <tr><td>Responsible reviewer</td><td>{record.assignedTo || "Unassigned"}</td></tr>
                  <tr><td>Due date</td><td>{formatDate(record.dueDate)}</td></tr>
                  {record.escalationLevel && <tr><td>Escalation level</td><td>{record.escalationLevel}</td></tr>}
                  {isAction && record.nextFollowUp && <tr><td>Next follow-up</td><td>{formatDate(record.nextFollowUp)}</td></tr>}
                  {!isAction && <tr><td>Last revalidation</td><td>{record.lastRevalidation ? `${record.lastRevalidation} on ${formatDateTime(record.lastRevalidatedAt)}` : "Not yet revalidated"}</td></tr>}
                  {Object.keys(evidence).map((k) => (
                    <tr key={k}><td>{prettyKey(k)}</td><td>{showValue(evidence[k])}</td></tr>
                  ))}
                </tbody>
              </table>
              <div className="cbs-warning" style={{ marginTop: 12 }}>
                {isAction
                  ? "Care and its documentation happen in the clinical modules. An action is completed only when its completion evidence is in the source records (or by an approved exception); opening it does not change its status."
                  : "Corrections are made in the module that owns the record (HIV, Laboratory...), never here. After correcting it, record the correction and click Revalidate."}
              </div>
            </div>
          </div>

          <div className="card">
            <div className="card-header cbs-section-header">
              <h5 className="card-title">Follow-up history</h5>
            </div>
            <div className="card-body">
              <ul className="cbs-history">
                {data.history.map((h) => {
                  const details = parseJson(h.details) || {};
                  return (
                    <li key={h.id}>
                      <strong>{HISTORY_LABEL[h.action] || h.action}</strong>
                      {h.toStatus && h.fromStatus !== h.toStatus ? ` (${h.fromStatus ? statusLabel(kind, h.fromStatus) : "new"} to ${statusLabel(kind, h.toStatus)})` : ""}
                      {h.note && <div>{h.note}</div>}
                      {h.actionDate && <div className="who">Action date: {formatDate(h.actionDate)}</div>}
                      {details.evidenceReference && <div className="who">Evidence: {details.evidenceReference}</div>}
                      {details.sourceReference && <div className="who">Source record: {details.sourceReference}</div>}
                      {details.nextFollowUp && <div className="who">Next follow-up: {formatDate(details.nextFollowUp)}</div>}
                      {details.level && <div className="who">Escalated to: {details.level}{details.recipient ? ` (${details.recipient})` : ""}</div>}
                      {details.outcome && <div className="who">Outcome: {details.outcome}</div>}
                      <div className="who">{h.performedBy} on {formatDateTime(h.performedAt)}</div>
                    </li>
                  );
                })}
              </ul>
            </div>
          </div>
        </div>

        <div>
          {closed && (
            <div className="cbs-side-card">
              <h6>Closed</h6>
              <div className="body">
                {record.status === "CLOSED_EXCEPTION"
                  ? `This ${isAction ? "action" : "finding"} was closed by an approved exception. It stays closed, even if a later refresh finds it again.`
                  : `This ${isAction ? "action" : "finding"} is ${statusLabel(kind, record.status).toLowerCase()}. It reopens automatically if a later refresh finds it outstanding again.`}
              </div>
            </div>
          )}
          {!perms.manage && !closed && (
            <div className="cbs-side-card">
              <h6>Read only</h6>
              <div className="body">You can view this item but do not have permission to manage AHD follow-up.</div>
            </div>
          )}

          {canManage && (
            <>
              <div className="cbs-side-card">
                <h6>{isAction ? "Assign case manager / clinical reviewer" : "Assign data quality reviewer"}</h6>
                <div className="body">
                  <Input type="select" value={form.assignee} onChange={set("assignee")} aria-label="Assign to">
                    <option value="">Select a user</option>
                    {users.map((u) => <option key={u.userName} value={u.userName}>{u.fullName || u.userName}</option>)}
                  </Input>
                  <ActionButton disabled={!form.assignee || saving} onClick={() => run("assign", { assignedTo: form.assignee }, "Assigned.")}>
                    Assign
                  </ActionButton>
                </div>
              </div>

              {!isAction && ["OPEN", "ASSIGNED", "ESCALATED", "ACTION_PENDING"].includes(record.status) && (
                <div className="cbs-side-card">
                  <h6>Review</h6>
                  <div className="body">
                    <ActionButton disabled={saving} onClick={() => run("start-review", {}, "Review started.")}>Start Review</ActionButton>
                  </div>
                </div>
              )}

              <div className="cbs-side-card">
                <h6>{isAction ? "Record follow-up" : "Record correction / clarification"}</h6>
                <div className="body">
                  <Label for="i-note">{isAction ? "Action taken" : "What was checked or corrected"}</Label>
                  <Input id="i-note" type="textarea" rows={3} value={form.note} onChange={set("note")} />
                  <Label for="i-date" style={{ marginTop: 6 }}>Date</Label>
                  <Input id="i-date" type="date" value={form.actionDate} max={today()} onChange={set("actionDate")} />
                  <Label for="i-evidence" style={{ marginTop: 6 }}>{isAction ? "Evidence reference" : "Source record corrected"}</Label>
                  <Input id="i-evidence" value={form.evidence} onChange={set("evidence")}
                         placeholder={isAction ? "e.g. clinic visit of 12 Nov, CrAg result" : "e.g. VL result of 3 Oct in Laboratory"} />
                  {isAction && (
                    <>
                      <Label for="i-next" style={{ marginTop: 6 }}>Next follow-up (optional)</Label>
                      <Input id="i-next" type="date" value={form.nextFollowUp} min={today()} onChange={set("nextFollowUp")} />
                    </>
                  )}
                  <ActionButton disabled={!form.note.trim() || !form.actionDate || saving}
                                onClick={() => run(isAction ? "follow-up" : "correction", followUp(false),
                                  isAction ? "Follow-up recorded." : "Recorded. The finding is Action Pending.")}>
                    {isAction ? "Save follow-up" : "Save (correction pending)"}
                  </ActionButton>{" "}
                  <ActionButton disabled={!form.note.trim() || !form.actionDate || (isAction && !form.evidence.trim()) || saving}
                                onClick={() => run(isAction ? "follow-up" : "correction", followUp(true),
                                  isAction ? "Completion recorded. Verify to close it." : "Correction recorded. Revalidate to confirm.")}>
                    {isAction ? "Record completion" : "Correction done"}
                  </ActionButton>
                  <div style={{ marginTop: 10 }}>
                    <ActionButton disabled={saving}
                                  onClick={() => run(isAction ? "verify" : "revalidate", {}, isAction ? "Verification finished. See the history." : "Revalidation finished. See the history.")}>
                      {isAction ? "Verify completion" : "Request revalidation"}
                    </ActionButton>
                  </div>
                </div>
              </div>

              <div className="cbs-side-card">
                <h6>Escalate</h6>
                <div className="body">
                  <Input type="select" value={form.level} onChange={set("level")} aria-label="Escalation level">
                    <option value="">Escalation level</option>
                    {ESCALATION_LEVELS.map((l) => <option key={l} value={l}>{l}</option>)}
                  </Input>
                  <Input style={{ marginTop: 6 }} value={form.recipient} onChange={set("recipient")} placeholder="Recipient (optional)" />
                  <Input style={{ marginTop: 6 }} type="textarea" rows={2} value={form.escalateNote} onChange={set("escalateNote")} placeholder="Reason for escalation" />
                  <ActionButton disabled={!form.level || !form.escalateNote.trim() || saving}
                                onClick={() => run("escalate", { level: form.level, recipient: form.recipient, note: form.escalateNote }, "Escalated.")}>
                    Escalate
                  </ActionButton>
                </div>
              </div>

              {perms.approve && (
                <div className="cbs-side-card">
                  <h6>Close by approved exception</h6>
                  <div className="body">
                    <Input type="textarea" rows={2} value={form.exception} onChange={set("exception")} placeholder="Justification (recorded with your name as approver)" />
                    <ActionButton disabled={!form.exception.trim() || saving}
                                  onClick={() => run("close-exception", { note: form.exception }, "Closed by approved exception.")}>
                      Close by Approved Exception
                    </ActionButton>
                  </div>
                </div>
              )}
            </>
          )}
        </div>
      </div>
    </>
  );
};

export default ItemDetail;
