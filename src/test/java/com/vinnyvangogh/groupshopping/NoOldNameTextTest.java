package com.vinnyvangogh.groupshopping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The plugin is "Shopping Run" (Board 2026-11-30). No string literal under src/main, and none of the player-facing
 * files, still says "Group Shopping". The ids stay as they are ({@code group-shopping}, {@code GroupShoppingPlugin}):
 * other plugins address it by them, and they are lower case or one word, so the pattern does not match them.
 */
public class NoOldNameTextTest
{
	private static final Pattern OLD = Pattern.compile("Group Shopping");
	private static final String[] PLAYER_FILES = {"runelite-plugin.properties", "README.md", "SETUP.md",
		"HUB-READY.md"};

	@Test
	public void noPlayerFacingStringUsesTheOldName() throws IOException
	{
		Path main = Paths.get("src/main");
		assertTrue("run from the repo root", Files.isDirectory(main));
		List<String> bad = new ArrayList<>();
		try (Stream<Path> files = Files.walk(main))
		{
			for (Path p : files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList()))
			{
				bad.addAll(NoGimTextTest.offenders(Files.readAllLines(p, StandardCharsets.UTF_8), p.toString(), OLD));
			}
		}
		assertEquals("old name in player-facing strings:\n" + String.join("\n", bad), 0, bad.size());
	}

	@Test
	public void theDescriptorAndTheDocsSayShoppingRun() throws IOException
	{
		for (String file : PLAYER_FILES)
		{
			String text = new String(Files.readAllBytes(Paths.get(file)), StandardCharsets.UTF_8);
			assertEquals(file + " still says Group Shopping", false, OLD.matcher(text).find());
		}
		String props = new String(Files.readAllBytes(Paths.get("runelite-plugin.properties")),
			StandardCharsets.UTF_8);
		assertTrue(props, props.contains("displayName=Shopping Run"));
		assertEquals("Shopping Run", GroupShoppingPlugin.class.getAnnotation(
			net.runelite.client.plugins.PluginDescriptor.class).name());
	}

	@Test
	public void theScanCatchesWhatItShould()
	{
		List<String> lines = new ArrayList<>();
		lines.add("String a = \"Group Shopping: update\";");
		lines.add("// \"Group Shopping in a comment\"");
		lines.add("String b = \"group-shopping\";");
		assertEquals(1, NoGimTextTest.offenders(lines, "x", OLD).size());
	}
}
