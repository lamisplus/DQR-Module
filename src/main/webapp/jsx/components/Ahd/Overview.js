import React, { useEffect, useState } from "react";
import ahdApi, { errorMessage } from "./ahdApi";
import { DateRangeFilter, PRIMARY, SummaryCard, cardValue } from "../Cbs/common";

/**
 * AHD Overview Dashboard: three unique-client cards and five criterion cards, each opening the
 * list behind its number with the period kept (US-02, US-02A). Criterion counts can overlap,
 * so they are never added up (AC-02-03).
 */
const Overview = ({ overview, onNavigate }) => {
  const [range, setRange] = useState({ from: "", to: "" });
  const [periodCards, setPeriodCards] = useState(null);
  const [periodError, setPeriodError] = useState(null);
  const hasRange = Boolean(range.from || range.to);

  useEffect(() => {
    if (!hasRange || !overview.cards) {
      setPeriodCards(null);
      setPeriodError(null);
      return undefined;
    }
    let cancelled = false;
    setPeriodCards(null);
    ahdApi
      .overview(range)
      .then((d) => {
        if (!cancelled) {
          setPeriodCards(d.cards || {});
          setPeriodError(null);
        }
      })
      .catch((e) => !cancelled && setPeriodError(errorMessage(e, "Could not load the counts for this period.")));
    return () => {
      cancelled = true;
    };
  }, [range, hasRange, overview]);

  const cards = hasRange ? periodCards || {} : overview.cards || {};
  const loadingPeriod = hasRange && !periodCards && !periodError;
  const value = (v) => (loadingPeriod ? "..." : cardValue(v, overview.processing));
  const open = overview.cards ? (screen, preset = {}) => () => onNavigate(screen, { ...preset, from: range.from, to: range.to }) : () => undefined;

  return (
    <>
      <h4 style={{ color: PRIMARY }}>AHD Overview Dashboard</h4>
      <p className="text-muted">Monitor clients for AHD, data quality issues and required clinical follow-up.</p>

      <div className="cbs-filters">
        <DateRangeFilter idPrefix="ahd-o" from={range.from} to={range.to} onChange={(from, to) => setRange({ from, to })}
                         fromLabel="Reporting period from" toLabel="Reporting period to" />
        {hasRange && (
          <div>
            <button type="button" className="btn btn-link p-0" onClick={() => setRange({ from: "", to: "" })}>
              Reset
            </button>
          </div>
        )}
      </div>
      {hasRange && (
        <p className="text-muted" style={{ marginTop: -6 }}>
          A client counts in the period when the record that made them qualify is dated in it (ART start, restart,
          post-EAC or low-level viral load sample, or the child's last clinical contact).
        </p>
      )}
      {periodError && <div className="cbs-warning error">{periodError}</div>}

      <h4 style={{ color: PRIMARY, marginTop: 6 }}>AHD Monitoring Summary</h4>
      <div className="cbs-cards">
        <SummaryCard value={value(cards.ahdClients)} label="AHD Clients"
                     help="Unique clients meeting at least one AHD monitoring criterion. View Clients opens the AHD Client List."
                     onClick={overview.cards ? open("clients") : undefined} />
        <SummaryCard value={value(cards.clientsWithFlags)} label="Clients with DQ Flags" accent="#ed6c02"
                     help="AHD clients with at least one unresolved data quality finding"
                     onClick={overview.cards ? open("clients", { flags: "with" }) : undefined} />
        <SummaryCard value={value(cards.clientsWithActions)} label="Clients with Outstanding Clinical Actions" accent={"rgb(153,46,98)"}
                     help="AHD clients with at least one outstanding clinical action"
                     onClick={overview.cards ? open("clients", { actions: "with" }) : undefined} />
      </div>

      <h4 style={{ color: PRIMARY, marginTop: 6 }}>
        AHD Criteria Breakdown <small className="text-muted" style={{ fontSize: 13, fontWeight: "normal" }}>(clients may qualify for more than one criterion)</small>
      </h4>
      <div className="cbs-cards">
        {(cards.criteria || []).map((c) => (
          <SummaryCard key={c.code} value={value(c.count)} label={c.title} help={`${c.code}: ${c.description}`}
                       onClick={open("clients", { criterion: c.code })} />
        ))}
        {!cards.criteria && ["Recently on ART", "Children Under Five", "Unsuppressed Post-EAC", "Persistent Low-Level Viraemia", "Restarted on ART"].map((t) => (
          <SummaryCard key={t} value={value(null)} label={t} />
        ))}
      </div>

      {overview.cards && !hasRange && (
        <>
          <h4 style={{ color: PRIMARY, marginTop: 6 }}>AHD classification of monitored clients</h4>
          <div className="cbs-cards">
            <SummaryCard value={value(cards.ahdYes)} label="AHD Yes" accent="#c62828"
                         help="Under 5, or CD4 below 200, or WHO stage 3/4" onClick={open("clients", { classification: "YES" })} />
            <SummaryCard value={value(cards.ahdNo)} label="AHD No" accent="#2e7d32"
                         help="CD4 200 or above and WHO stage 1/2" onClick={open("clients", { classification: "NO" })} />
            <SummaryCard value={value(cards.ahdUnable)} label="Unable to Determine" accent="#1565c0"
                         help="CD4 or WHO stage missing, too old, or on an unapproved boundary"
                         onClick={open("clients", { classification: "UNABLE_TO_DETERMINE" })} />
          </div>
        </>
      )}
    </>
  );
};

export default Overview;
