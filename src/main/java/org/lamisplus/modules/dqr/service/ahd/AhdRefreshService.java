package org.lamisplus.modules.dqr.service.ahd;

import lombok.extern.slf4j.Slf4j;
import org.lamisplus.modules.dqr.domain.ahd.AhdAssessment;
import org.lamisplus.modules.dqr.domain.ahd.AhdSettings;
import org.lamisplus.modules.dqr.domain.ahd.AhdSource;
import org.lamisplus.modules.dqr.domain.ahd.entity.AhdRefreshRun;
import org.lamisplus.modules.dqr.repository.ahd.AhdRefreshRunRepository;
import org.lamisplus.modules.dqr.repository.cbs.CbsClinicalRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Re-evaluates a facility's AHD rules from the clinical tables, one refresh at a time on its own
 * thread (like CbsRefreshService). Also evaluates a single client for the client screen and for
 * verification/revalidation, so all routes use the same rules and records (FR-NAV-03).
 */
@Slf4j
@Service
public class AhdRefreshService {

    private final AhdSourceLoader loader;
    private final AhdEngine engine;
    private final AhdStore store;
    private final AhdSettingsService settings;
    private final AhdRefreshRunRepository runRepository;
    private final CbsClinicalRepository cbsClinical;
    private final TransactionTemplate tx;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ahd-refresh");
        t.setDaemon(true);
        return t;
    });
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    public AhdRefreshService(AhdSourceLoader loader, AhdEngine engine, AhdStore store, AhdSettingsService settings,
                             AhdRefreshRunRepository runRepository, CbsClinicalRepository cbsClinical,
                             @Qualifier("ahdTransactionTemplate") TransactionTemplate tx) {
        this.loader = loader;
        this.engine = engine;
        this.store = store;
        this.settings = settings;
        this.runRepository = runRepository;
        this.cbsClinical = cbsClinical;
        this.tx = tx;
    }

    @PostConstruct
    public void init() {
        try {
            runRepository.failInterruptedRuns();
        } catch (Exception e) {
            // the tables may not exist yet on the very first start
            log.debug("AHD refresh table not ready: {}", e.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public boolean isRunning(Long facilityId) {
        return running.contains(facilityId);
    }

    /** One client evaluated live today, or null when the client is not in the facility. */
    public AhdAssessment assessClient(Long facilityId, String personUuid) {
        LocalDate today = LocalDate.now();
        AhdSource source = loader.loadClient(facilityId, personUuid, today);
        return source == null ? null : engine.assess(source, today, settings.current());
    }

    public AhdSource loadClient(Long facilityId, String personUuid) {
        return loader.loadClient(facilityId, personUuid, LocalDate.now());
    }

    /** Queues a refresh unless one is already running for the facility. Returns false when skipped. */
    public boolean requestRefresh(Long facilityId, String user) {
        if (!running.add(facilityId)) {
            return false;
        }
        executor.submit(() -> {
            try {
                refresh(facilityId, user);
            } finally {
                running.remove(facilityId);
            }
        });
        return true;
    }

    // 3am by default, after the CBS refresh. Override with dqr.ahd.refresh-cron.
    @Scheduled(cron = "${dqr.ahd.refresh-cron:0 0 3 * * *}")
    public void nightlyRefresh() {
        List<Long> facilities = cbsClinical.facilitiesWithHivPatients();
        log.info("AHD nightly refresh for {} facilities", facilities.size());
        facilities.forEach(f -> requestRefresh(f, AhdStore.SYSTEM_USER));
    }

    private void refresh(Long facilityId, String user) {
        LocalDate today = LocalDate.now();
        AhdRefreshRun run = new AhdRefreshRun();
        run.setFacilityId(facilityId);
        run.setAsOfDate(today);
        run.setStatus("RUNNING");
        run.setTriggeredBy(user);
        run.setStartedAt(LocalDateTime.now());
        run = runRepository.save(run);
        long started = System.currentTimeMillis();
        try {
            AhdSettings cfg = settings.current();
            Map<String, AhdSource> sources = loader.loadFacility(facilityId, today);
            Map<String, AhdAssessment> assessments = new HashMap<>(sources.size() * 2);
            for (AhdSource s : sources.values()) {
                assessments.put(s.getPatient().getPersonUuid(), engine.assess(s, today, cfg));
            }
            long runId = run.getId();
            int[] counts = tx.execute(status -> store.saveFacility(runId, facilityId, today, cfg, sources, assessments));
            run.setClientsAssessed(sources.size());
            run.setClientsQualifying(counts[0]);
            run.setFindingsActive(counts[1]);
            run.setActionsActive(counts[2]);
            finish(run, "COMPLETED", null);
            log.info("AHD refresh facility {}: {} clients assessed, {} qualifying, {} findings, {} actions in {} ms",
                    facilityId, sources.size(), counts[0], counts[1], counts[2], System.currentTimeMillis() - started);
        } catch (Exception e) {
            log.error("AHD refresh failed for facility {}", facilityId, e);
            finish(run, "FAILED", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void finish(AhdRefreshRun run, String status, String error) {
        run.setStatus(status);
        run.setErrorMessage(error);
        run.setFinishedAt(LocalDateTime.now());
        runRepository.save(run);
    }
}
