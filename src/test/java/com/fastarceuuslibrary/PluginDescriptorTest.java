package com.fastarceuuslibrary;

import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.kourendlibrary.KourendLibraryPlugin;
import org.junit.Test;

public class PluginDescriptorTest
{
	/** RuneLite matches conflicts by plugin name, so a rename upstream would silently undo D-020. */
	@Test
	public void conflictsWithKourendLibraryByItsCurrentName()
	{
		String kourendLibrary = KourendLibraryPlugin.class.getAnnotation(PluginDescriptor.class).name();
		String[] conflicts = FastArceuusLibraryPlugin.class.getAnnotation(PluginDescriptor.class).conflicts();
		assertTrue(Arrays.toString(conflicts) + " should name " + kourendLibrary,
			Arrays.asList(conflicts).contains(kourendLibrary));
	}
}
