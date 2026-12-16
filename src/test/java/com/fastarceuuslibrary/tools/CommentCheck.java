package com.fastarceuuslibrary.tools;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CommentCheck
{
	public static void main(String[] args) throws Exception
	{
		String base = args[0];
		Map<String, Integer> before = new HashMap<>();
		for (String path : javaFiles("ls-tree", "-r", "--name-only", base))
		{
			for (Map.Entry<Integer, String> comment : comments(git("show", base + ":" + path)))
			{
				before.merge(comment.getValue(), 1, Integer::sum);
			}
		}

		List<String> added = new ArrayList<>();
		for (String path : javaFiles("ls-files", "--cached", "--others", "--exclude-standard"))
		{
			Path file = Paths.get(path);
			if (!Files.exists(file))
			{
				continue;
			}
			for (Map.Entry<Integer, String> comment : comments(Files.readString(file)))
			{
				String text = comment.getValue();
				if (before.getOrDefault(text, 0) > 0)
				{
					before.merge(text, -1, Integer::sum);
				}
				else if (!text.contains("Copyright"))
				{
					added.add(path + ":" + comment.getKey() + ": " + text);
				}
			}
		}

		if (!added.isEmpty())
		{
			System.err.println("New comments in Java code since " + base + " (D-027). Say it in the code or leave it out:");
			added.forEach(line -> System.err.println("  " + line));
			System.exit(1);
		}
	}

	public static List<Map.Entry<Integer, String>> comments(String source)
	{
		List<Map.Entry<Integer, String>> comments = new ArrayList<>();
		int line = 1;
		for (int i = 0; i < source.length(); i++)
		{
			char c = source.charAt(i);
			char next = i + 1 < source.length() ? source.charAt(i + 1) : 0;
			if (c == '\n')
			{
				line++;
			}
			else if (c == '"' || c == '\'')
			{
				for (i++; i < source.length() && source.charAt(i) != c; i++)
				{
					if (source.charAt(i) == '\\')
					{
						i++;
					}
				}
			}
			else if (c == '/' && (next == '/' || next == '*'))
			{
				int end = next == '/' ? source.indexOf('\n', i) : source.indexOf("*/", i + 2);
				end = end < 0 ? source.length() : end;
				String text = source.substring(i + 2, end);
				comments.add(new SimpleEntry<>(line, text.replaceAll("(?m)^\\s*\\*", " ").trim().replaceAll("\\s+", " ")));
				line += text.chars().filter(ch -> ch == '\n').count();
				i = next == '/' ? end - 1 : end + 1;
			}
		}
		return comments;
	}

	private static List<String> javaFiles(String... command) throws IOException, InterruptedException
	{
		List<String> files = new ArrayList<>();
		for (String path : git(command).split("\n"))
		{
			if (path.endsWith(".java"))
			{
				files.add(path);
			}
		}
		return files;
	}

	private static String git(String... args) throws IOException, InterruptedException
	{
		List<String> command = new ArrayList<>(List.of("git"));
		command.addAll(List.of(args));
		Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (InputStream in = process.getInputStream())
		{
			in.transferTo(out);
		}
		if (process.waitFor() != 0)
		{
			throw new IOException("git " + String.join(" ", args) + " failed");
		}
		return out.toString(StandardCharsets.UTF_8);
	}
}
