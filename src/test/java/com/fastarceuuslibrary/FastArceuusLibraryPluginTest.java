package com.fastarceuuslibrary;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Launches RuneLite in developer mode with this plugin loaded: {@code ./gradlew run}. */
public class FastArceuusLibraryPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(FastArceuusLibraryPlugin.class);
		RuneLite.main(args);
	}
}
