package com.fastarceuuslibrary;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/**
 * Launches RuneLite in developer mode with this plugin: {@code ./gradlew run}. With
 * {@code ./gradlew run -Ptiming} it also loads the developer-only {@link TimingLogPlugin}.
 */
public class FastArceuusLibraryPluginTest
{
	public static void main(String[] args) throws Exception
	{
		if (Boolean.getBoolean("fal.timing"))
		{
			ExternalPluginManager.loadBuiltin(FastArceuusLibraryPlugin.class, TimingLogPlugin.class);
		}
		else
		{
			ExternalPluginManager.loadBuiltin(FastArceuusLibraryPlugin.class);
		}
		RuneLite.main(args);
	}
}
