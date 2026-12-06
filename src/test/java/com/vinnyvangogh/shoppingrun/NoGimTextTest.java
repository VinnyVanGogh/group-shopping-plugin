package com.vinnyvangogh.shoppingrun;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Shopping Run never names another plugin to the player (Board 2026-11-29): no string literal under src/main says
 * "GIM" or "Group Ironman". Internal ids are lower case ({@code gim-utilities}, {@code gimutilities}) and comments are
 * not read, so the read-only import and the docs may still name it.
 */
public class NoGimTextTest
{
	private static final Pattern LITERAL = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");
	private static final Pattern BANNED = Pattern.compile("GIM|Group Ironman");

	static List<String> offenders(List<String> lines, String file)
	{
		return offenders(lines, file, BANNED);
	}

	/** String literals in {@code lines} (comments skipped) that match {@code banned}, as "file:line: literal". */
	static List<String> offenders(List<String> lines, String file, Pattern banned)
	{
		List<String> out = new ArrayList<>();
		boolean inBlock = false;
		for (int i = 0; i < lines.size(); i++)
		{
			String line = lines.get(i).trim();
			if (inBlock)
			{
				inBlock = !line.contains("*/");
				continue;
			}
			if (line.startsWith("/*"))
			{
				inBlock = !line.contains("*/");
				continue;
			}
			if (line.startsWith("//") || line.startsWith("*"))
			{
				continue;
			}
			Matcher m = LITERAL.matcher(line);
			while (m.find())
			{
				if (banned.matcher(m.group(1)).find())
				{
					out.add(file + ":" + (i + 1) + ": " + m.group());
				}
			}
		}
		return out;
	}

	@Test
	public void noPlayerFacingStringNamesGim() throws IOException
	{
		Path main = Paths.get("src/main");
		assertTrue("run from the repo root", Files.isDirectory(main));
		List<String> bad = new ArrayList<>();
		try (Stream<Path> files = Files.walk(main))
		{
			for (Path p : files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList()))
			{
				bad.addAll(offenders(Files.readAllLines(p, StandardCharsets.UTF_8), p.toString()));
			}
		}
		assertEquals("player-facing text names GIM:\n" + String.join("\n", bad), 0, bad.size());
	}

	@Test
	public void playerFacingDocsAndTagsNeverMentionGim() throws IOException
	{
		Pattern anyGim = Pattern.compile("\\bgim\\b|Group Ironman", Pattern.CASE_INSENSITIVE);
		for (String file : new String[]{"README.md", "SETUP.md", "runelite-plugin.properties"})
		{
			String text = new String(Files.readAllBytes(Paths.get(file)), StandardCharsets.UTF_8);
			assertEquals(file + " mentions GIM", false, anyGim.matcher(text).find());
		}
		String[] tags = ShoppingRunPlugin.class.getAnnotation(
			net.runelite.client.plugins.PluginDescriptor.class).tags();
		for (String tag : tags)
		{
			assertEquals("PluginDescriptor tag mentions GIM: " + tag, false, anyGim.matcher(tag).find());
		}
	}

	@Test
	public void theScanCatchesWhatItShould()
	{
		List<String> lines = new ArrayList<>();
		lines.add("String a = \"needs GIM Utilities\";");
		lines.add("// \"GIM in a comment\"");
		lines.add(" * \"GIM in javadoc\"");
		lines.add("String b = \"gim-utilities\";");
		lines.add("String c = \"for your Group Ironman\";");
		assertEquals(2, offenders(lines, "x").size());
	}
}
