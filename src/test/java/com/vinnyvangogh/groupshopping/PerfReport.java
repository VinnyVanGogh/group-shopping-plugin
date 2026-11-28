package com.vinnyvangogh.groupshopping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One run's figures, as the one-line minute summary and as the JSON that
 * {@code ./gradlew perfReport} reads.
 *
 * <p>Dev and test code only: it lives in src/test and is never packaged for
 * the Hub, which is why it may use java.nio.file directly. Main code has no
 * file access at all (HubRulesTest). The directory is {@code -Dperf.outDir},
 * set by the Gradle tasks to {@code .perf/} in the project, which is
 * gitignored.
 */
final class PerfReport
{
	static final String SLUG = "group-shopping";

	private PerfReport()
	{
	}

	/** {@code group-shopping perf: tick.snapshot n=100 avg=0.2ms p95=0.4ms max=1.1ms | ...}. */
	static String summaryLine(PerfRecorder recorder)
	{
		StringBuilder line = new StringBuilder(SLUG).append(" perf:");
		boolean any = false;
		for (Map.Entry<String, PerfStats.Snapshot> e : recorder.timers().entrySet())
		{
			PerfStats.Snapshot s = e.getValue();
			if (s.count == 0)
			{
				continue;
			}
			any = true;
			line.append(String.format(Locale.ROOT, " %s n=%d avg=%.2fms p95=%.2fms max=%.2fms |",
				e.getKey(), s.count, s.avgMs(), s.p95Ms(), s.maxMs()));
		}
		for (Map.Entry<String, Long> e : recorder.counters().entrySet())
		{
			any = true;
			line.append(' ').append(e.getKey()).append('=').append(e.getValue()).append(" |");
		}
		for (Map.Entry<String, Long> e : recorder.peakGauges().entrySet())
		{
			any = true;
			line.append(' ').append(e.getKey()).append(" peak=").append(e.getValue()).append(" |");
		}
		return any ? line.toString() : SLUG + " perf: no samples this interval";
	}

	/** Every budget breach across the recorder's timers. */
	static List<String> breaches(PerfRecorder recorder, PerfBudget budget)
	{
		List<String> out = new java.util.ArrayList<>();
		recorder.timers().forEach((name, stats) -> out.addAll(budget.breaches(name, stats)));
		return out;
	}

	static String toJson(String mode, PerfRecorder recorder, PerfBudget budget)
	{
		StringBuilder json = new StringBuilder();
		json.append("{\"plugin\":\"").append(SLUG).append("\",\"mode\":\"").append(mode)
			.append("\",\"time\":\"").append(Instant.now()).append("\",\"timers\":{");
		boolean first = true;
		for (Map.Entry<String, PerfStats.Snapshot> e : recorder.timers().entrySet())
		{
			PerfStats.Snapshot s = e.getValue();
			json.append(first ? "" : ",").append('"').append(escape(e.getKey())).append("\":")
				.append(String.format(Locale.ROOT,
					"{\"count\":%d,\"avgMs\":%.4f,\"p50Ms\":%.4f,\"p95Ms\":%.4f,\"maxMs\":%.4f}",
					s.count, s.avgMs(), s.p50Ms(), s.p95Ms(), s.maxMs()));
			first = false;
		}
		json.append("},\"counters\":").append(longMap(recorder.counters()));
		json.append(",\"peaks\":").append(longMap(recorder.peakGauges()));
		json.append(",\"breaches\":[");
		List<String> breaches = breaches(recorder, budget);
		for (int i = 0; i < breaches.size(); i++)
		{
			json.append(i == 0 ? "" : ",").append('"').append(escape(breaches.get(i))).append('"');
		}
		return json.append("]}").toString();
	}

	private static String longMap(Map<String, Long> values)
	{
		StringBuilder out = new StringBuilder("{");
		boolean first = true;
		for (Map.Entry<String, Long> e : values.entrySet())
		{
			out.append(first ? "" : ",").append('"').append(escape(e.getKey())).append("\":").append(e.getValue());
			first = false;
		}
		return out.append('}').toString();
	}

	private static String escape(String s)
	{
		return s.replace("\\", "\\\\").replace("\"", "\\\"");
	}

	/** Where reports go: {@code -Dperf.outDir}, else {@code .perf} under the working directory. */
	static Path outDir()
	{
		return Paths.get(System.getProperty("perf.outDir", ".perf"));
	}

	/**
	 * Saves a report as {@code <fileStem>.json}, overwriting the same stem so a
	 * long run keeps one file; {@code perfReport} reads the newest per mode.
	 * Returns the path, or null when it cannot write: a read-only checkout must
	 * not fail a perf test, the assertions already did their job.
	 */
	static Path save(String fileStem, String mode, PerfRecorder recorder, PerfBudget budget)
	{
		try
		{
			Path dir = outDir();
			Files.createDirectories(dir);
			Path file = dir.resolve(fileStem + ".json");
			Files.write(file, toJson(mode, recorder, budget).getBytes(StandardCharsets.UTF_8));
			return file;
		}
		catch (IOException | RuntimeException e)
		{
			return null;
		}
	}
}
