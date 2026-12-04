package com.fastarceuuslibrary.core.nav;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import lombok.Value;

/** A one-way move between two tiles that isn't ordinary walking (stairs, railing jump). */
@Value
public class Transport
{
	public enum Kind
	{
		STAIRS,
		RAILING
	}

	int originX;
	int originY;
	int originPlane;
	int destX;
	int destY;
	int destPlane;
	Kind kind;
	int agilityLevel;

	public static List<Transport> loadLibrary()
	{
		try (InputStream in = Transport.class.getResourceAsStream("/com/fastarceuuslibrary/transports.tsv"))
		{
			if (in == null)
			{
				throw new IllegalStateException("transports.tsv resource missing");
			}
			return parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
		}
		catch (IOException e)
		{
			throw new IllegalStateException("Unable to read transports", e);
		}
	}

	static List<Transport> parse(BufferedReader reader) throws IOException
	{
		List<Transport> out = new ArrayList<>();
		String line;
		while ((line = reader.readLine()) != null)
		{
			line = line.trim();
			if (line.isEmpty() || line.startsWith("#"))
			{
				continue;
			}
			String[] cols = line.split("\t");
			String[] o = cols[0].trim().split(" ");
			String[] d = cols[1].trim().split(" ");
			out.add(new Transport(
				Integer.parseInt(o[0]), Integer.parseInt(o[1]), Integer.parseInt(o[2]),
				Integer.parseInt(d[0]), Integer.parseInt(d[1]), Integer.parseInt(d[2]),
				Kind.valueOf(cols[2].trim()),
				Integer.parseInt(cols[3].trim())));
		}
		return out;
	}
}
