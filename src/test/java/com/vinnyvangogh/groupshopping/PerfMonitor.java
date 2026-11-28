package com.vinnyvangogh.groupshopping;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;

/**
 * The dev-run monitor: everything {@link PerfProbe} reports, an event-thread
 * watchdog, an optional client-thread watchdog, GC pauses and allocation, one
 * summary line a minute, and a warning when a budget is exceeded.
 *
 * <p>Lives in src/test, so a Plugin Hub build cannot contain it. It starts
 * from the launcher ({@code ./gradlew run}) and, when the plugin is sideloaded
 * from the shadow jar, from {@link PerfMonitorPlugin}.
 *
 * <p>The minute summary logs at INFO and a breach at WARN. Both are dev-run
 * only, so the "no per-event INFO logs" rule for shipped code does not apply.
 */
@Slf4j
final class PerfMonitor
{
	private final PerfBudget budget;
	private final PerfRecorder window = new PerfRecorder();
	private final PerfRecorder run = new PerfRecorder();
	private final PerfFanOut sink = new PerfFanOut(window, run);
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r ->
	{
		Thread t = new Thread(r, "perf-monitor");
		t.setDaemon(true);
		return t;
	});
	private final PerfWatchdog edtWatchdog;
	private final PerfWatchdog clientWatchdog;
	private final PerfGcSampler gc = new PerfGcSampler(sink);
	private final String reportName = "dev-" + System.currentTimeMillis();
	private final long summarySeconds = Long.getLong("perf.summarySeconds", 60L);

	private PerfMonitor(PerfBudget budget, Consumer<Runnable> clientPoster)
	{
		this.budget = budget;
		this.edtWatchdog = new PerfWatchdog("edt", "AWT-EventQueue", SwingUtilities::invokeLater,
			budget.edtStallMs, sink, scheduler);
		this.clientWatchdog = clientPoster == null ? null
			: new PerfWatchdog("client", "Client", clientPoster, budget.edtStallMs, sink, scheduler);
	}

	/**
	 * Starts monitoring and installs the probe sink.
	 *
	 * @param clientPoster runs a task on the client thread ({@code clientThread::invokeLater}), or null
	 *                     to skip the client-thread watchdog
	 */
	static PerfMonitor start(PerfBudget budget, Consumer<Runnable> clientPoster)
	{
		PerfMonitor monitor = new PerfMonitor(budget, clientPoster);
		PerfProbe.install(monitor.sink);
		monitor.edtWatchdog.start();
		if (monitor.clientWatchdog != null)
		{
			monitor.clientWatchdog.start();
		}
		monitor.scheduler.scheduleWithFixedDelay(monitor.gc::sample, 1, 1, TimeUnit.SECONDS);
		monitor.scheduler.scheduleWithFixedDelay(monitor::summarize,
			monitor.summarySeconds, monitor.summarySeconds, TimeUnit.SECONDS);
		log.info("{} perf monitor on (dev run): client {}ms avg / {}ms max, overlay p95 {}ms, stall {}ms",
			PerfReport.SLUG, budget.clientAvgMs, budget.clientMaxMs, budget.overlayP95Ms, budget.edtStallMs);
		return monitor;
	}

	/** Stops everything and writes the final report. Never blocks on the scheduler. */
	void stop()
	{
		PerfProbe.uninstall();
		edtWatchdog.stop();
		if (clientWatchdog != null)
		{
			clientWatchdog.stop();
		}
		scheduler.shutdownNow();
		summarize();
	}

	private void summarize()
	{
		try
		{
			log.info("{}", PerfReport.summaryLine(window));
			for (String breach : PerfReport.breaches(window, budget))
			{
				log.warn("{} perf: BUDGET EXCEEDED {}", PerfReport.SLUG, breach);
			}
			PerfReport.save(reportName, "dev", run, budget);
			window.reset();
		}
		catch (RuntimeException e)
		{
			log.debug("perf summary failed", e);
		}
	}
}
