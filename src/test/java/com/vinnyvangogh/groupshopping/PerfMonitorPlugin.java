package com.vinnyvangogh.groupshopping;

import javax.inject.Inject;
import javax.inject.Named;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/**
 * Starts {@link PerfMonitor} inside a developer-mode client.
 *
 * <p>Test sources only, so it cannot reach a Hub build; it is a developer
 * plugin, so a normal client never lists it. The launcher loads it next to the
 * plugin ({@code ./gradlew run}). A plugin sideloaded from the shadow jar
 * carries it too, because the jar includes the test classes.
 *
 * <p>It only runs in developer mode or with {@code -Dperf.monitor=true}, and
 * {@code -Dperf.monitor=false} turns it off.
 *
 * <p>{@code tick.all-plugins} brackets the whole GameTick dispatch with the
 * highest and lowest subscriber priority, so it is every plugin's tick work
 * together, not just this one's. Per-plugin figures come from
 * {@link PerfProbe} calls inside the plugin.
 */
@PluginDescriptor(
	name = "Group Shopping perf monitor",
	description = "Dev-only performance monitor for Group Shopping",
	developerPlugin = true
)
public class PerfMonitorPlugin extends Plugin
{
	@Inject
	private ClientThread clientThread;

	@Inject
	@Named("developerMode")
	private boolean developerMode;

	private PerfMonitor monitor;
	private long tickStart;

	@Override
	protected void startUp()
	{
		String flag = System.getProperty("perf.monitor");
		boolean on = flag == null ? developerMode : Boolean.parseBoolean(flag);
		if (on)
		{
			monitor = PerfMonitor.start(PerfBudget.defaults(), clientThread::invokeLater);
		}
	}

	@Override
	protected void shutDown()
	{
		if (monitor != null)
		{
			monitor.stop();
			monitor = null;
		}
	}

	@Subscribe(priority = Float.MAX_VALUE)
	public void onGameTickFirst(GameTick tick)
	{
		tickStart = PerfProbe.start();
	}

	@Subscribe(priority = -Float.MAX_VALUE)
	public void onGameTickLast(GameTick tick)
	{
		PerfProbe.end("tick.all-plugins", tickStart);
	}
}
