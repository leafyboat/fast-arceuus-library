package com.fastarceuuslibrary.tools;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.junit.Test;

public class CommentCheckTest
{
	@Test
	public void findsCommentsButNotTextInStrings()
	{
		String source = "class A\n"
			+ "{\n"
			+ "\t/**\n"
			+ "\t * Javadoc\n"
			+ "\t *   spans lines\n"
			+ "\t */\n"
			+ "\tString url = \"https://x // not /* a comment\";\n"
			+ "\tchar quote = '\"'; // trailing\n"
			+ "\tString escaped = \"\\\" // still a string\";\n"
			+ "\tint a = 4 / 2; /* block */ int b = 1;\n"
			+ "}\n";
		assertEquals(Arrays.asList("3: Javadoc spans lines", "8: trailing", "10: block"),
			CommentCheck.comments(source).stream()
				.map(comment -> comment.getKey() + ": " + comment.getValue())
				.collect(Collectors.toList()));
	}
}
