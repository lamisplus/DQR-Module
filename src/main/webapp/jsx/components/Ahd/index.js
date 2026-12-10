import React, { useCallback, useEffect, useRef, useState } from "react";
import { Card, CardContent } from "@material-ui/core";
import { Button } from "semantic-ui-react";
import { toast } from "react-toastify";
import { FaSyncAlt } from "react-icons/fa";
import ahdApi, { errorMessage } from "./ahdApi";
import { ACCENT, formatDate, formatDateTime } from "../Cbs/common";
import Overview from "./Overview";
import ClientList from "./ClientList";
import ClientAssessment from "./ClientAssessment";
import Monitoring from "./Monitoring";
import ItemDetail from "./ItemDetail";
import Reports from "./Reports";
import "./ahd.css";

// The four main tabs, in the order the spec fixes (acceptance test 1)
const NAV = [
  { key: "overview", label: "Overview" },
  { key: "clients", label: "AHD Client List" },
  { key: "monitoring", label: "Monitoring & Follow-up" },
  { key: "reports", label: "Reports & Exports" },
];

/**
 * AHD Alert Monitoring. Works like the CBS tab: one component switches between the screens and
 * remembers where each detail page was opened from, so "Back" returns to the same list and filters.
 */
const Ahd = () => {
  const [view, setView] = useState("overview");
  const [overview, setOverview] = useState(null);
  const [permissions, setPermissions] = useState({});
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  // filters handed from a card to the list it opens, kept while visiting a client and coming back
  const [preset, setPreset] = useState({});
  const [client, setClient] = useState(null); // { personUuid, from }
  const [item, setItem] = useState(null); // { type, id, from }
  const pollRef = useRef(null);

  const loadOverview = useCallback(() => {
    return ahdApi
      .overview()
      .then((data) => {
        setOverview(data);
        setLoadError(null);
        return data;
      })
      .catch((error) => {
        setLoadError(errorMessage(error, "Could not load AHD monitoring data."));
        return null;
      })
      .finally(() => setLoading(false));
  }, []);

  const stopPolling = () => {
    if (pollRef.current) {
      clearInterval(pollRef.current);
      pollRef.current = null;
    }
  };

  const startPolling = useCallback(() => {
    stopPolling();
    pollRef.current = setInterval(() => {
      ahdApi
        .refreshStatus()
        .then((status) => {
          if (!status.processing) {
            stopPolling();
            loadOverview().then((data) => {
              if (data && data.latestRunFailed) toast.error("The AHD refresh failed. The previous results are still shown.");
              else toast.success("AHD monitoring data refreshed.");
            });
          }
        })
        .catch(() => stopPolling());
    }, 4000);
  }, [loadOverview]);

  useEffect(() => {
    ahdApi.permissions().then(setPermissions).catch(() => setPermissions({}));
    loadOverview().then((data) => {
      if (data && data.processing) startPolling();
    });
    return stopPolling;
  }, [loadOverview, startPolling]);

  const refresh = () => {
    ahdApi
      .refresh()
      .then((data) => {
        setOverview((old) => ({ ...(old || {}), ...data, processing: true }));
        toast.info(data.started ? "Re-evaluating AHD rules. This can take a minute." : "A refresh is already running.");
        startPolling();
      })
      .catch((error) => toast.error(errorMessage(error)));
  };

  const go = (key, filters = {}) => {
    setPreset(filters);
    setView(key);
    window.scrollTo(0, 0);
  };

  const openClient = (personUuid, from) => {
    setClient({ personUuid, from: from || view });
    setView("client");
    window.scrollTo(0, 0);
  };

  const openItem = (type, id, from) => {
    setItem({ type, id, from: from || view });
    setView("item");
    window.scrollTo(0, 0);
  };

  const processing = overview && overview.processing;
  const lastRefresh = overview && overview.lastSuccessfulRefresh;
  const activeNav = view === "client" ? (client && client.from === "monitoring" ? "monitoring" : "clients")
    : view === "item" ? "monitoring" : view;

  if (loading) return <div className="cbs-empty">Loading AHD monitoring data...</div>;
  if (loadError && !overview) return <div className="cbs-warning error">{loadError}</div>;

  return (
    <Card className="cbs ahd">
      <CardContent>
        <h2>AHD Alert Monitoring</h2>

        <div className="cbs-context">
          <span>
            Facility: <strong>{overview.facilityName || "-"}</strong>
          </span>
          <span>
            Assessed as of: <strong>{formatDate(overview.asOfDate)}</strong>
          </span>
          <span>
            Last successful refresh: <strong>{lastRefresh ? formatDateTime(lastRefresh.finishedAt) : "Never"}</strong>
          </span>
          <Button
            className="cbs-refresh-btn"
            style={{ backgroundColor: ACCENT, color: "#fff" }}
            onClick={refresh}
            disabled={processing}
            loading={processing}
          >
            <FaSyncAlt /> {processing ? "Refreshing..." : "Refresh data"}
          </Button>
        </div>

        {processing && (
          <div className="cbs-warning">AHD rules are being re-evaluated. Figures update automatically when it finishes.</div>
        )}
        {!processing && !lastRefresh && (
          <div className="cbs-warning">
            AHD monitoring has not been run for this facility yet. Click <strong>Refresh data</strong> to run it now;
            it also runs automatically every night.
          </div>
        )}
        {overview.stale && !processing && (
          <div className="cbs-warning">
            Stale data: the last successful refresh was on {formatDateTime(lastRefresh.finishedAt)}. Figures may be out of date.
          </div>
        )}
        {overview.latestRunFailed && !processing && (
          <div className="cbs-warning error">
            The latest refresh failed{overview.latestRun && overview.latestRun.errorMessage ? `: ${overview.latestRun.errorMessage}` : ""}.
            The results shown are from the last successful refresh.
          </div>
        )}

        <div className="cbs-subnav" role="tablist">
          {NAV.map((n) => (
            <button
              key={n.key}
              type="button"
              role="tab"
              aria-selected={activeNav === n.key}
              className={activeNav === n.key ? "active" : ""}
              onClick={() => go(n.key)}
            >
              {n.label}
            </button>
          ))}
        </div>

        {view === "overview" && <Overview overview={overview} onNavigate={go} />}
        {view === "clients" && (
          <ClientList preset={preset} onPresetChange={setPreset} onOpenClient={(id) => openClient(id, "clients")}
                      onNavigate={go} />
        )}
        {view === "client" && client && (
          <ClientAssessment
            personUuid={client.personUuid}
            permissions={permissions}
            onBack={() => setView(client.from === "client" ? "clients" : client.from)}
            onOpenItem={(type, id) => openItem(type, id, "client")}
          />
        )}
        {view === "monitoring" && (
          <Monitoring preset={preset} permissions={permissions} onPresetChange={setPreset} onOpenItem={(type, id) => openItem(type, id, "monitoring")}
                      onOpenClient={(id) => openClient(id, "monitoring")} onNavigate={go} />
        )}
        {view === "item" && item && (
          <ItemDetail
            type={item.type}
            id={item.id}
            permissions={permissions}
            onBack={() => setView(item.from)}
            onOpenClient={(id) => openClient(id, "item")}
            onChanged={loadOverview}
          />
        )}
        {view === "reports" && <Reports permissions={permissions} preset={preset} />}
      </CardContent>
    </Card>
  );
};

export default Ahd;
