import React, { useEffect, useRef, useState } from "react";
import MaterialTable from "material-table";
import { Input, Label } from "reactstrap";
import { Button } from "semantic-ui-react";
import ahdApi, { errorMessage } from "./ahdApi";
import { tableIcons } from "../Cbs/PatientList";
import { ACCENT, DateRangeFilter, PRIMARY, formatDate, tableOptions, useLatestRequest } from "../Cbs/common";
import { CLASSIFICATION, CRITERIA, ClassificationBadge, criterionByCode } from "./constants";

const EMPTY = { search: "", criterion: "", classification: "", flags: "", actions: "", from: "", to: "" };

/**
 * The AHD Client List (US-03) and, when opened from a criterion card, the criterion-specific list
 * (US-04). Filters live in the parent, so coming back from a client shows the same list (AC-04-03).
 */
const ClientList = ({ preset, onPresetChange, onOpenClient, onNavigate }) => {
  const tableRef = useRef();
  const filters = { ...EMPTY, ...preset };
  const [total, setTotal] = useState(null);
  const [error, setError] = useState(null);
  const firstRender = useRef(true);
  const criterion = criterionByCode(filters.criterion);

  useEffect(() => {
    if (firstRender.current) {
      firstRender.current = false;
      return undefined;
    }
    const timer = setTimeout(() => tableRef.current && tableRef.current.onQueryChange(), 400);
    return () => clearTimeout(timer);
    // preset is the filter state, so the table reloads whenever a filter changes
  }, [preset]);

  const update = (changes) => onPresetChange({ ...filters, ...changes });
  const set = (key) => (e) => update({ [key]: e.target.value });
  const hasFilters = Object.keys(EMPTY).some((k) => filters[k]);

  // only the newest request may fill the table, so "Clear filters" can't be undone by a slow earlier answer
  const latest = useLatestRequest();

  const load = (query) =>
    latest(
      ahdApi.clients({
        ...filters,
        page: query.page,
        size: query.pageSize,
        sort: query.orderBy ? query.orderBy.field : "patientId",
        direction: query.orderDirection || "asc",
      })
    )
      .then((data) => {
        setError(null);
        setTotal(data.totalElements);
        return { data: data.content, page: data.page, totalCount: data.totalElements };
      })
      .catch((e) => {
        setError(errorMessage(e, "Could not load the AHD client list."));
        return { data: [], page: 0, totalCount: 0 };
      });

  const viewAlerts = (r) => (
    <button type="button" className="cbs-link" onClick={(e) => { e.stopPropagation(); onOpenClient(r.personUuid); }}>
      View Alerts
    </button>
  );

  const columns = criterion
    ? [
        { title: "Client ID", field: "patientId", render: (r) => r.patientId || "-" },
        { title: "Facility", field: "facilityName", sorting: false },
        { title: criterion.dateLabel, field: "criterionDate", sorting: false, render: (r) => formatDate(r.criterionDate) },
        { title: "AHD classification", field: "classification", render: (r) => <ClassificationBadge value={r.classification} /> },
        { title: "DQ flags", field: "openFlags" },
        { title: "Clinical actions", field: "openActions" },
        { title: "Action", field: "personUuid", sorting: false, render: viewAlerts },
      ]
    : [
        { title: "Client ID", field: "patientId", render: (r) => r.patientId || "-" },
        { title: "Facility", field: "facilityName", sorting: false },
        { title: "AHD criterion(s)", field: "criteriaLabel", sorting: false,
          render: (r) => (r.criteriaLabel ? r.criteriaLabel.split(", ").map((c) => <div key={c}>{c}</div>) : <span className="text-muted">Not qualifying</span>) },
        { title: "Age", field: "ageYears" },
        { title: "AHD classification", field: "classification", render: (r) => <ClassificationBadge value={r.classification} /> },
        { title: "DQ flags", field: "openFlags" },
        { title: "Clinical actions", field: "openActions" },
        { title: "Action", field: "personUuid", sorting: false, render: viewAlerts },
      ];

  return (
    <>
      <h4 style={{ color: PRIMARY }}>{criterion ? `AHD Criterion: ${criterion.title}` : "AHD Client List"}</h4>

      {criterion ? (
        <div className="ahd-criterion-box">
          <div className="big">{total === null ? "..." : Number(total).toLocaleString()}</div>
          <div>
            <div style={{ color: PRIMARY, fontWeight: "bold", fontSize: 16 }}>clients meeting this criterion</div>
            <div className="text-muted">Criterion {criterion.code}: {criterion.title}</div>
          </div>
        </div>
      ) : (
        <div className="ahd-criterion-box">
          <div className="big">{total === null ? "..." : Number(total).toLocaleString()}</div>
          <div>
            <div style={{ color: PRIMARY, fontWeight: "bold", fontSize: 16 }}>qualifying clients</div>
            <div className="text-muted">One row per client | Your current facility</div>
          </div>
        </div>
      )}

      <div className="cbs-filters">
        <div>
          <Label for="ahd-search">Client ID / Hospital number</Label>
          <Input id="ahd-search" value={filters.search} onChange={set("search")} placeholder="Search..." />
        </div>
        {!criterion && (
          <div>
            <Label for="ahd-criterion">AHD criterion</Label>
            <Input id="ahd-criterion" type="select" value={filters.criterion} onChange={set("criterion")}>
              <option value="">All criteria</option>
              {CRITERIA.map((c) => <option key={c.code} value={c.code}>{c.title}</option>)}
            </Input>
          </div>
        )}
        <div>
          <Label for="ahd-flags">DQ flag</Label>
          <Input id="ahd-flags" type="select" value={filters.flags} onChange={set("flags")}>
            <option value="">All</option>
            <option value="with">With unresolved DQ flags</option>
            <option value="without">No unresolved DQ flags</option>
          </Input>
        </div>
        <div>
          <Label for="ahd-actions">Clinical actions</Label>
          <Input id="ahd-actions" type="select" value={filters.actions} onChange={set("actions")}>
            <option value="">All</option>
            <option value="with">With outstanding actions</option>
            <option value="without">No outstanding actions</option>
          </Input>
        </div>
        <div>
          <Label for="ahd-class">AHD classification</Label>
          <Input id="ahd-class" type="select" value={filters.classification} onChange={set("classification")}>
            <option value="">All</option>
            {Object.keys(CLASSIFICATION).map((k) => <option key={k} value={k}>{CLASSIFICATION[k].label}</option>)}
          </Input>
        </div>
        <DateRangeFilter idPrefix="ahd-c" from={filters.from} to={filters.to} onChange={(from, to) => update({ from, to })}
                         fromLabel="Reporting period from" toLabel="Reporting period to" />
        <div>
          <Button disabled={!hasFilters} onClick={() => onPresetChange(criterion ? { criterion: filters.criterion } : {})}
                  style={{ backgroundColor: ACCENT, color: "#fff" }}>
            Clear filters
          </Button>
        </div>
      </div>

      {error && <div className="cbs-warning error">{error}</div>}

      <MaterialTable
        tableRef={tableRef}
        icons={tableIcons}
        title={criterion ? `Clients meeting ${criterion.title}` : "AHD clients"}
        data={load}
        onRowClick={(e, row) => onOpenClient(row.personUuid)}
        localization={{ body: { emptyDataSourceMessage: "No matching clients" } }}
        columns={columns}
        options={{ ...tableOptions, sorting: true }}
      />
      <div className="cbs-context" style={{ marginTop: 10 }}>
        {criterion && (
          <>
            <button type="button" className="cbs-link" onClick={() => onNavigate("overview")}>Return to Overview</button>
            <span>/</span>
            <button type="button" className="cbs-link" onClick={() => onPresetChange({ ...filters, criterion: "" })}>All AHD Clients</button>
          </>
        )}
        {!criterion && <span>Select View Alerts to open the client's AHD assessment, alerts and follow-up.</span>}
      </div>
    </>
  );
};

export default ClientList;
