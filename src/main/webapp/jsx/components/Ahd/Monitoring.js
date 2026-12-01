import React, { useEffect, useRef, useState } from "react";
import MaterialTable from "material-table";
import { Input, Label } from "reactstrap";
import { Button } from "semantic-ui-react";
import ahdApi, { errorMessage } from "./ahdApi";
import { tableIcons } from "../Cbs/PatientList";
import { ACCENT, DateRangeFilter, PRIMARY, formatDate, tableOptions } from "../Cbs/common";
import { ACTION_STATUS, CRITERIA, FINDING_STATUS, PriorityBadge, StatusBadge } from "./constants";

const LISTS = [
  { key: "actions", itemType: "ACTION", className: "", label: (c) => `Outstanding Clinical Actions (${c ? c.outstandingActions : "..."})` },
  { key: "findings", itemType: "FINDING", className: "dq", label: (c) => `Data Quality Findings (${c ? c.clientsWithFindings : "..."} clients)` },
  { key: "supervisor", itemType: "", className: "sup", label: (c) => `Supervisor & Escalation Review (${c ? c.supervisorReview : "..."})` },
];

const EMPTY = { list: "actions", status: "OUTSTANDING", assignedTo: "", criterion: "", search: "", from: "", to: "" };

/**
 * Monitoring & Follow-up workspace (US-11, US-13): separate clinical action and DQ finding
 * worklists plus the supervisor list of overdue, long-unassigned and escalated items. Opening a
 * row never changes its status; this page doesn't generate a report by itself.
 */
const Monitoring = ({ preset, onPresetChange, onOpenItem, onOpenClient, onNavigate }) => {
  const tableRef = useRef();
  const filters = { ...EMPTY, ...preset };
  const [counts, setCounts] = useState(null);
  const [assignees, setAssignees] = useState([]);
  const [error, setError] = useState(null);
  const firstRender = useRef(true);
  const list = LISTS.find((l) => l.key === filters.list) || LISTS[0];
  const statusOptions = list.itemType === "FINDING" ? FINDING_STATUS : list.itemType === "ACTION" ? ACTION_STATUS : {};

  const shared = { assignedTo: filters.assignedTo, criterion: filters.criterion, search: filters.search, from: filters.from, to: filters.to };

  useEffect(() => {
    ahdApi.assignees().then(setAssignees).catch(() => setAssignees([]));
  }, []);

  useEffect(() => {
    ahdApi.report(shared).then((d) => setCounts(d.counts)).catch(() => setCounts(null));
    if (firstRender.current) {
      firstRender.current = false;
      return undefined;
    }
    const timer = setTimeout(() => tableRef.current && tableRef.current.onQueryChange(), 400);
    return () => clearTimeout(timer);
  }, [preset]);

  const update = (changes) => onPresetChange({ ...filters, ...changes });
  const set = (key) => (e) => update({ [key]: e.target.value });

  const load = (query) =>
    ahdApi
      .items({
        ...shared,
        itemType: list.itemType,
        status: list.key === "supervisor" ? "OUTSTANDING" : filters.status,
        flag: list.key === "supervisor" ? "supervisor" : "",
        page: query.page,
        size: query.pageSize,
      })
      .then((data) => {
        setError(null);
        return { data: data.content, page: data.page, totalCount: data.totalElements };
      })
      .catch((e) => {
        setError(errorMessage(e, "Could not load the worklist."));
        return { data: [], page: 0, totalCount: 0 };
      });

  const open = (r) => onOpenItem(r.itemType === "ACTION" ? "actions" : "findings", r.id);

  return (
    <>
      <h4 style={{ color: PRIMARY }}>AHD Monitoring & Follow-up</h4>
      <p className="text-muted">Review, assign, update and resolve clinical actions and data quality findings.</p>

      <div className="ahd-worklist-toggle">
        {LISTS.map((l) => (
          <button key={l.key} type="button" className={`${l.className}${l.key === list.key ? " active" : ""}`}
                  onClick={() => update({ list: l.key, status: "OUTSTANDING" })}>
            {l.label(counts)}
          </button>
        ))}
      </div>

      <div className="cbs-filters">
        <div>
          <Label for="ahd-m-search">Client ID / Hospital number</Label>
          <Input id="ahd-m-search" value={filters.search} onChange={set("search")} placeholder="Search..." />
        </div>
        <div>
          <Label for="ahd-m-reviewer">Assigned reviewer</Label>
          <Input id="ahd-m-reviewer" type="select" value={filters.assignedTo} onChange={set("assignedTo")}>
            <option value="">All</option>
            <option value="UNASSIGNED">Unassigned</option>
            {assignees.map((u) => <option key={u} value={u}>{u}</option>)}
          </Input>
        </div>
        {list.key !== "supervisor" && (
          <div>
            <Label for="ahd-m-status">Status</Label>
            <Input id="ahd-m-status" type="select" value={filters.status} onChange={set("status")}>
              <option value="OUTSTANDING">Outstanding</option>
              <option value="CLOSED">Closed</option>
              <option value="">All</option>
              {Object.keys(statusOptions).map((s) => <option key={s} value={s}>{statusOptions[s][0]}</option>)}
            </Input>
          </div>
        )}
        <div>
          <Label for="ahd-m-criterion">AHD criterion</Label>
          <Input id="ahd-m-criterion" type="select" value={filters.criterion} onChange={set("criterion")}>
            <option value="">All</option>
            {CRITERIA.map((c) => <option key={c.code} value={c.title}>{c.title}</option>)}
          </Input>
        </div>
        <DateRangeFilter idPrefix="ahd-m" from={filters.from} to={filters.to} onChange={(from, to) => update({ from, to })}
                         fromLabel="Identified from" toLabel="Identified to" />
        <div>
          <Button onClick={() => onNavigate("reports", shared)} style={{ backgroundColor: ACCENT, color: "#fff" }}>
            Generate Report
          </Button>
        </div>
      </div>

      {list.key === "supervisor" && (
        <div className="cbs-warning">
          Items past their due date, unassigned for too long, or escalated. Supervisors can reassign, record escalation
          review and close items here through each item's page.
        </div>
      )}
      {error && <div className="cbs-warning error">{error}</div>}

      <MaterialTable
        key={list.key}
        tableRef={tableRef}
        icons={tableIcons}
        title={list.label(counts)}
        data={load}
        onRowClick={(e, row) => open(row)}
        localization={{ body: { emptyDataSourceMessage: "No matching items" } }}
        columns={[
          { title: "Client ID", field: "patientId", sorting: false,
            render: (r) => <button type="button" className="cbs-link" onClick={(e) => { e.stopPropagation(); onOpenClient(r.personUuid); }}>{r.patientId || "-"}</button> },
          { title: "Item / Finding", field: "title", sorting: false,
            render: (r) => (
              <>
                <strong>{r.itemType === "ACTION" ? r.title : r.detail}</strong>
                <div className="text-muted">{r.ruleCode}{r.itemType === "ACTION" ? ` - ${r.detail}` : ""}</div>
              </>
            ) },
          { title: "Priority", field: "priority", sorting: false, render: (r) => <PriorityBadge value={r.priority} /> },
          { title: "AHD criterion", field: "criteriaLabel", sorting: false },
          { title: "Date identified", field: "dateIdentified", sorting: false, render: (r) => formatDate(r.dateIdentified) },
          { title: "Due", field: "dueDate", sorting: false,
            render: (r) => <span className={r.overdue ? "text-danger" : ""}>{formatDate(r.dueDate)}{r.overdue ? " (overdue)" : ""}</span> },
          { title: "Assigned reviewer", field: "assignedTo", sorting: false,
            render: (r) => r.assignedTo || <span className={r.unassignedTooLong ? "text-danger" : "text-muted"}>Unassigned</span> },
          { title: "Status", field: "status", sorting: false, render: (r) => <StatusBadge type={r.itemType} status={r.status} /> },
          { title: "Action", field: "id", sorting: false,
            render: (r) => <button type="button" className="cbs-link" onClick={(e) => { e.stopPropagation(); open(r); }}>
              {r.itemType === "ACTION" ? "Open Action" : "View Finding"}</button> },
        ]}
        options={{ ...tableOptions, sorting: false }}
      />
      <div className="cbs-context" style={{ marginTop: 10 }}>
        Record follow-up and update status in the selected action or finding; reports are generated under Reports & Exports.
      </div>
    </>
  );
};

export default Monitoring;
