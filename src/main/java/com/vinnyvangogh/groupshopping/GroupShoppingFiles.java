package com.vinnyvangogh.groupshopping;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.Callable;
import net.runelite.client.util.Filepath;

/**
 * The plugin's files, kept in {@code .runelite/plugin-data/group-shopping} through
 * RuneLite's Filepath API. The Plugin Hub requires the Filepath API for new
 * plugins (reviewer on runelite/plugin-hub#20149); {@code java.io.File} and
 * {@code RuneLite.RUNELITE_DIR} fail {@code HubRulesTest}.
 *
 * <p>Disk IO never runs on the client thread: call these from an executor or
 * the OkHttp pool, then hop back with {@code clientThread.invoke}.
 */
class GroupShoppingFiles
{
	/** {@code Plugin::getPluginDirectory}: resolved per call, so tests can pass a temp root. */
	private final Callable<Filepath> dataDirectory;

	GroupShoppingFiles(Callable<Filepath> dataDirectory)
	{
		this.dataDirectory = dataDirectory;
	}

	Filepath file(String name) throws Exception
	{
		return dataDirectory.call().joinSegment(name);
	}

	/** The file's text, or null when it does not exist yet. */
	String read(String name) throws Exception
	{
		Filepath file = file(name);
		if (!file.isFile())
		{
			return null;
		}
		try (InputStream in = file.openInputStream())
		{
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/**
	 * Writes through a temp file and a move, so a crash mid-write leaves the
	 * old file rather than half of the new one.
	 */
	void write(String name, String text) throws Exception
	{
		Filepath file = file(name);
		Filepath dir = file.getParent();
		dir.createDirectories();
		Filepath tmp = dir.createTempFile(name, ".tmp");
		try
		{
			try (OutputStream out = tmp.openOutputStream())
			{
				out.write(text.getBytes(StandardCharsets.UTF_8));
			}
			tmp.moveTo(file, StandardCopyOption.REPLACE_EXISTING);
		}
		finally
		{
			deleteQuietly(tmp);
		}
	}

	private static void deleteQuietly(Filepath tmp)
	{
		try
		{
			tmp.deleteIfExists();
		}
		catch (IOException ignored)
		{
			// The move already succeeded or the write already failed; a stray
			// temp file is not worth a second error.
		}
	}
}
