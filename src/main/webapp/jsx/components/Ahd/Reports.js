import React, { useCallback, useEffect, useState } from "react";
import { Input, Label } from "reactstrap";
import { Button } from "semantic-ui-react";
import { toast } from "react-toastify";
import { FaFileDownload } from "react-icons/fa";
import ahdApi, { errorMessage, saveCsv } from "./ahdApi";
import { ACCENT, DateRangeFilter, PRIMARY, SummaryCard, formatDateTime, useLatestRequest } from "../Cbs/common";
import { CRITERIA } from "./constants";

const INDICATORS = [
  ["clientsWithOutstandingActions", "Clients with outstanding actions", PRIMARY],
  ["assignedForReview", "Cases assigned for review", "#ed6c02"],
  ["supervisorReview", "Cases requiring supervisor review", "#c62828"],
  ["outstandingActions", "Outstanding clinical actions", "rgb(153,46,98)"],
  ["completedActions", "Completed clinical actions", "#2e7d32"],
  ["unresolvedFindings", "Unresolved DQ findings", "#ed6c02"],
  ["resolvedFindings", "Resolved DQ findings", "#2e7d32"],
];

const REPORTS = [
  ["summary", "AHD Monitoring and Follow-up Summary", "Indicators, outstanding actions by type and unresolved findings by field"],
  ["actions", "Outstanding AHD Actions", "Client, qualifying criterion, action, date identified, case manager and status"],
  ["findings", "Data Quality Report", "Source discrepancies and missing evidence with owner, age and revalidation result"],
  ["supervisor", "Escalation Review", "Overdue, unassigned and escalated items for facility supervisor review"],
  ["clients", "AHD Client List", "Every qualifying client with criteria, classification, DQ flags and actions"],
];

/**
 * Reports & Exports (Table 12): the AHD Monitoring and Follow-up Report with its filters, and the
 * authorized CSV exports. Generating or exporting never changes an action or finding.
 */
const Reports = ({ permissions, preset }) => {
  const [filters, setFilters] = useState({
    from: (preset && preset.from) || "",
    to: (preset && preset.to) || "",
    status: "OUTSTANDING",
    criterion: (preset && preset.criterion) || "",
    assignedTo: (preset && preset.assignedTo) || "",
  });
  const [assignees, setAssignees] = useState([]);
  const [data, setData] = useState(null);
  const [downloading, setDownloading] = useState(null);
  const [rules, setRules] = useState(null);
  const [generating, setGenerating] = useState(false);
  const [loadError, setLoadError] = useState(null);

  // only the newest request may fill the report, so changing filters quickly can't show an older answer
  const latest = useLatestRequest();

  /*
   * BA feedback "Cannot generate reports": the report already reloads whenever a filter changes, so pressing
   * Generate fetched the same figures again with no sign that anything happened, and if the server failed
   * the page sat on "Generating report..." for ever. Now the button spins while it works, a pressed Generate
   * always ends with a green "Report generated" or a red message, and a failure is shown on the page.
   */
  const generate = useCallback(
    (announce) => {
      setGenerating(true);
      latest(ahdApi.report(filters))
        .then((d) => {
          setData(d);
          setLoadError(null);
          if (announce) toast.success("Report generated with the filters shown.");
        })
        .catch((e) => {
          const message = errorMessage(e, "Could not generate the report.");
          setLoadError(message);
          if (announce) toast.error(message);
        })
        .finally(() => setGenerating(false));
    },
    [filters, latest]
  );

  // a filter change refreshes the report quietly; only a pressed Generate pops up a message
  useEffect(() => generate(false), [generate]);
  useEffect(() => {
    ahdApi.assignees().then(setAssignees).catch(() => setAssignees([]));
    ahdApi.rules().then(setRules).catch(() => setRules(null));
  }, []);

  const set = (key) => (e) => setFilters({ ...filters, [key]: e.target.value });

  const download = (report) => {
    setDownloading(report);
    ahdApi
      .exportReport({ report, ...filters })
      .then((blob) => saveCsv(blob, report))
      .catch((e) => toast.error(errorMessage(e, "The export failed. No file was created.")))
      .finally(() => setDownloading(null));
  };

  const perms = permissions || {};
  const counts = (data && data.counts) || {};

  return (
    <>
      <h4 style={{ color: PRIMARY }}>AHD Monitoring and Follow-up Report</h4>
      <p className="text-muted">
        Filter by reporting period, criterion and responsible reviewer. The cards count every status; the action status
        filter applies to the CSV exports.
      </p>

      <div className="cbs-filters">
        <DateRangeFilter idPrefix="ahd-r" from={filters.from} to={filters.to} onChange={(from, to) => setFilters((f) => ({ ...f, from, to }))}
                         fromLabel="Reporting period from" toLabel="Reporting period to" />
        <div>
          <Label for="ahd-r-status">Action status</Label>
          <Input id="ahd-r-status" type="select" value={filters.status} onChange={set("status")}>
            <option value="OUTSTANDING">Outstanding</option>
            <option value="CLOSED">Closed</option>
            <option value="">All</option>
          </Input>
        </div>
        <div>
          <Label for="ahd-r-criterion">Criterion</Label>
          <Input id="ahd-r-criterion" type="select" value={filters.criterion} onChange={set("criterion")}>
            <option value="">All</option>
            {CRITERIA.map((c) => <option key={c.code} value={c.title}>{c.title}</option>)}
          </Input>
        </div>
        <div>
          <Label for="ahd-r-reviewer">Responsible reviewer</Label>
          <Input id="ahd-r-reviewer" type="select" value={filters.assignedTo} onChange={set("assignedTo")}>
            <option value="">All</option>
            <option value="UNASSIGNED">Unassigned</option>
            {assignees.map((u) => <option key={u} value={u}>{u}</option>)}
          </Input>
        </div>
        <div>
          <Button onClick={() => generate(true)} loading={generating} disabled={generating}
                  style={{ backgroundColor: ACCENT, color: "#fff" }}>Generate</Button>
        </div>
      </div>

      {loadError && <div className="cbs-warning error">{loadError}</div>}
      {!data && !loadError && <div className="cbs-empty">Generating report...</div>}
      {data && !data.lastSuccessfulRefresh && <div className="cbs-warning">AHD monitoring has not been run yet, so figures are not available.</div>}

      {data && (
        <>
          <div className="cbs-cards">
            {INDICATORS.map(([key, label, accent]) => (
              <SummaryCard key={key} value={counts[key] == null ? "-" : Number(counts[key]).toLocaleString()} label={label}
                           accent={accent} help={data.definitions && data.definitions[key]} />
            ))}
          </div>

          <div className="ahd-two-col">
            <div className="card">
              <div className="card-header cbs-section-header"><h5 className="card-title">Outstanding clinical actions by type</h5></div>
              <div className="card-body">
                <table className="ahd-table">
                  <thead><tr><th>Action</th><th>Count</th></tr></thead>
                  <tbody>
                    {(data.actionsByType || []).map((r) => <tr key={r.name}><td>{r.name}</td><td>{r.count}</td></tr>)}
                  </tbody>
                </table>
                {(!data.actionsByType || data.actionsByType.length === 0) && <div className="text-muted">None.</div>}
              </div>
            </div>
            <div className="card">
              <div className="card-header cbs-section-header"><h5 className="card-title">Unresolved DQ findings by affected field</h5></div>
              <div className="card-body">
                <table className="ahd-table">
                  <thead><tr><th>Affected field</th><th>Count</th></tr></thead>
                  <tbody>
                    {(data.findingsByType || []).map((r) => <tr key={r.name}><td>{r.name}</td><td>{r.count}</td></tr>)}
                  </tbody>
                </table>
                {(!data.findingsByType || data.findingsByType.length === 0) && <div className="text-muted">None.</div>}
              </div>
            </div>
          </div>

          <div className="card">
            <div className="card-header cbs-section-header"><h5 className="card-title">Exports</h5></div>
            <div className="card-body">
              {/* say exactly what to ask for, so a greyed-out button isn't mistaken for a broken one */}
              {!perms.export && (
                <div className="cbs-warning">
                  You can view this report but can't download it: your role doesn't have the
                  {" "}<strong>"Export AHD monitoring reports"</strong> (ahd_export) permission. Ask your LAMISPlus
                  administrator to add it to your role.
                </div>
              )}
              <table className="ahd-table">
                <tbody>
                  {REPORTS.map(([key, title, text]) => (
                    <tr key={key}>
                      <td><strong>{title}</strong><div className="text-muted">{text}</div></td>
                      <td style={{ textAlign: "right", width: 170 }}>
                        <Button disabled={!perms.export || downloading === key} loading={downloading === key}
                                style={{ backgroundColor: ACCENT, color: "#fff" }} onClick={() => download(key)}>
                          <FaFileDownload /> CSV
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <div className="text-muted" style={{ marginTop: 8, fontSize: 13 }}>
                Each file includes the filters, generation time and rule versions. Exports are logged. Generated
                {" "}{formatDateTime(data.generatedAt)}.
              </div>
            </div>
          </div>
        </>
      )}

      {rules && (
        <div className="card">
          <div className="card-header cbs-section-header"><h5 className="card-title">Rules and settings in use</h5></div>
          <div className="card-body">
            <p className="text-muted">
              The rule catalogue with versions (the version is saved on every finding and action), and the thresholds the
              rules use. Thresholds are changed in the ahd_setting table and apply from the next refresh.
            </p>
            <div className="ahd-two-col">
              <table className="ahd-table">
                <thead><tr><th>Rule</th><th>Name</th><th>Status</th><th>What it checks</th></tr></thead>
                <tbody>
                  {rules.rules.map((r) => (
                    <tr key={r.code}>
                      <td>{r.code} v{r.version}</td>
                      <td>{r.title}</td>
                      <td>{r.active
                        ? <span className="cbs-badge" style={{ backgroundColor: "#2e7d32" }}>Active</span>
                        : <span className="cbs-badge" style={{ backgroundColor: "#6c757d" }}>Awaiting approval</span>}</td>
                      <td>{r.description}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <table className="ahd-table">
                <thead><tr><th>Setting</th><th>Value</th><th>Meaning</th></tr></thead>
                <tbody>
                  {rules.settings.map((x) => (
                    <tr key={x.settingKey}><td>{x.settingKey}</td><td><strong>{x.settingValue}</strong></td><td>{x.description}</td></tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </>
  );
};

export default Reports;
