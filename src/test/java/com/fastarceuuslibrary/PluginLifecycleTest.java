package com.fastarceuuslibrary;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.google.inject.Guice;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.overlay.OverlayManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/** Turning the plugin off and on against a mocked client, set up like RuneLite's own plugin tests. */
@RunWith(MockitoJUnitRunner.class)
public class PluginLifecycleTest
{
	private static final int WORLD = 301;

	@Mock
	@Bind
	private Client client;

	@Mock
	@Bind
	private ClientThread clientThread;

	@Mock
	@Bind
	private OverlayManager overlayManager;

	@Mock
	@Bind
	private ConfigManager configManager;

	@Mock
	@Bind
	private FastArceuusLibraryConfig config;

	@Mock
	@Bind
	private RouteOverlay routeOverlay;

	@Mock
	@Bind
	private RouteMinimapOverlay minimapOverlay;

	@Mock
	@Bind
	private RouteInfoOverlay infoOverlay;

	@Mock
	@Bind
	private InventoryAdviceOverlay inventoryOverlay;

	@Mock
	private Player player;

	@Inject
	private FastArceuusLibraryPlugin plugin;

	/** Work handed to the client thread, run by {@link #runClientThread()}. */
	private final List<Runnable> clientThreadQueue = new ArrayList<>();

	@Before
	public void before()
	{
		Guice.createInjector(BoundFieldModule.of(this)).injectMembers(this);
		doAnswer(call -> clientThreadQueue.add(call.getArgument(0))).when(clientThread).invoke(any(Runnable.class));
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getWorld()).thenReturn(WORLD);
		when(client.getLocalPlayer()).thenReturn(player);
		// Next to Professor Gracklebone, with this world's layout remembered from a minute ago.
		when(player.getWorldLocation()).thenReturn(new WorldPoint(1627, 3802, 0));
		when(configManager.getConfiguration(FastArceuusLibraryConfig.GROUP, "layoutMemory"))
			.thenReturn(WORLD + ":777:" + (System.currentTimeMillis() - 60_000) + ":0");
	}

	@After
	public void after() throws InterruptedException
	{
		if (plugin.getRouteService() != null)
		{
			plugin.shutDown();
			runClientThread();
		}
		for (Thread solver : solverThreads())
		{
			solver.join(30_000);
		}
	}

	@Test
	public void turningOffStopsTheSolverAndDropsTheService() throws InterruptedException
	{
		startInLibrary();
		List<Thread> solvers = solverThreads();
		assertFalse("the remembered layout should be solving", solvers.isEmpty());

		plugin.shutDown();
		runClientThread();

		assertNull(plugin.getRouteService());
		for (Thread solver : solvers)
		{
			solver.join(30_000);
			assertFalse(solver.isAlive());
		}
	}

	@Test
	public void turningBackOnBeforeTheClientThreadRunsKeepsTheNewService()
	{
		startInLibrary();
		RouteService first = plugin.getRouteService();

		plugin.shutDown();
		plugin.startUp();
		runClientThread();

		assertNotNull(plugin.getRouteService());
		assertNotSame(first, plugin.getRouteService());
	}

	/** Turns the plugin on while logged in and standing in the library, which starts a solve. */
	private void startInLibrary()
	{
		plugin.startUp();
		runClientThread();
		plugin.onGameTick(new GameTick());
	}

	private void runClientThread()
	{
		List<Runnable> queued = new ArrayList<>(clientThreadQueue);
		clientThreadQueue.clear();
		queued.forEach(Runnable::run);
	}

	private static List<Thread> solverThreads()
	{
		return Thread.getAllStackTraces().keySet().stream()
			.filter(t -> t.getName().equals("fal-solver"))
			.collect(Collectors.toList());
	}
}
