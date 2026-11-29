package com.vinnyvangogh.groupshopping;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Loads the bundled text resources that sit next to this class. */
final class RegionNames
{
	private RegionNames()
	{
	}

	/** A bundled text resource next to this class, or "" when missing or unreadable. */
	static String resource(String name)
	{
		// getResourceAsStream, never getResource: the resource is inside a jar, not a file.
		try (InputStream stream = RegionNames.class.getResourceAsStream(name))
		{
			if (stream == null)
			{
				return "";
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			int n;
			while ((n = stream.read(buf)) > 0)
			{
				out.write(buf, 0, n);
			}
			return new String(out.toByteArray(), StandardCharsets.UTF_8);
		}
		catch (IOException e)
		{
			return "";
		}
	}
}
