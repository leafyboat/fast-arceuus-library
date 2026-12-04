package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.LayoutTracker;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.nav.DistanceField;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.plan.Plan;
import com.fastarceuuslibrary.core.plan.PlayerState;
import com.google.inject.Provides;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Fast Arceuus Library",
	description = "Optimal book-collection routes for the Arceuus Library: which books to grab, in what order, and when to restock",
	tags = {"arceuus", "kourend", "library", "magic", "runecraft", "route", "books"}
)
public class FastArceuusLibraryPlugin extends Plugin
{
	private static final Pattern BOOK_EXTRACTOR = Pattern.compile("'<col=0000ff>(.*)</col>'");
	private static final Pattern TAG_MATCHER = Pattern.compile("(<[^>]*>)");
	private static final String NOTHING_FOUND = "You don't find anything useful here.";
	private static final String BOOKS_SHIFTED = "You hear the shifting of books due to a mysterious force";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	@Getter(AccessLevel.PACKAGE)
	private FastArceuusLibraryConfig config;

	@Inject
	private RouteOverlay routeOverlay;

	@Inject
	private RouteMinimapOverlay minimapOverlay;

	@Inject
	private RouteInfoOverlay infoOverlay;

	@Getter(AccessLevel.PACKAGE)
	private final LayoutTracker tracker = new LayoutTracker();

	@Getter(AccessLevel.PACKAGE)
	private RouteService routeService;

	@Getter(AccessLevel.PACKAGE)
	private final Set<NPC> customerNpcs = new HashSet<>();

	// Player state
	@Getter(AccessLevel.PACKAGE)
	private int inventoryMask;
	@Getter(AccessLevel.PACKAGE)
	private Customer requestCustomer;
	@Getter(AccessLevel.PACKAGE)
	private Book requestBook;
	private Customer lastHelped;
	private WorldPoint lastBookcaseClick;
	private WorldPoint lastBookcaseAnimatedOn;
	private String lastDialogKey;
	private int lastWorld = -1;

	// Session statistics
	@Getter(AccessLevel.PACKAGE)
	private int deliveries;
	private Instant firstDelivery;
	private Instant lastDelivery;

	// Derived state for overlays
	@Getter(AccessLevel.PACKAGE)
	private boolean inLibrary;
	@Getter(AccessLevel.PACKAGE)
	private volatile int[] playerLegPath = new int[0];
	@Getter(AccessLevel.PACKAGE)
	private volatile int[] bookcaseHitCounts = new int[0];
	private int hitCountsVersion = -1;
	private int lastPlayerNode = -1;
	private RouteService.Snapshot lastSnapshot;
	private RouteService.Settings lastSettings;
	private int lastTrackerVersion = -1;
	private boolean dirty = true;

	@Provides
	FastArceuusLibraryConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FastArceuusLibraryConfig.class);
	}

	@Override
	protected void startUp()
	{
		routeService = new RouteService();
		overlayManager.add(routeOverlay);
		overlayManager.add(minimapOverlay);
		overlayManager.add(infoOverlay);
		dirty = true;
		clientThread.invoke(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				updateInventory();
			}
		});
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(routeOverlay);
		overlayManager.remove(minimapOverlay);
		overlayManager.remove(infoOverlay);
		routeService.shutdown();
		tracker.reset();
		customerNpcs.clear();
		requestCustomer = null;
		requestBook = null;
		lastHelped = null;
		lastBookcaseClick = null;
		lastBookcaseAnimatedOn = null;
		lastDialogKey = null;
		lastSnapshot = null;
		lastSettings = null;
		lastTrackerVersion = -1;
		hitCountsVersion = -1;
		playerLegPath = new int[0];
		inLibrary = false;
		deliveries = 0;
		firstDelivery = null;
		lastDelivery = null;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (FastArceuusLibraryConfig.GROUP.equals(event.getGroup()))
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			customerNpcs.clear();
		}
		if (event.getGameState() == GameState.LOGGED_IN)
		{
			int world = client.getWorld();
			if (lastWorld != -1 && world != lastWorld)
			{
				// Book locations differ between worlds.
				tracker.reset();
				requestCustomer = null;
				requestBook = null;
				lastHelped = null;
			}
			lastWorld = world;
			dirty = true;
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		if (event.getMenuAction() == MenuAction.GAME_OBJECT_FIRST_OPTION && event.getMenuTarget().contains("Bookshelf"))
		{
			WorldView wv = client.getTopLevelWorldView();
			lastBookcaseClick = WorldPoint.fromScene(wv, event.getParam0(), event.getParam1(), wv.getPlane());
		}
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		if (event.getActor() == client.getLocalPlayer() && event.getActor().getAnimation() == AnimationID.HUMAN_PICKUPTABLE)
		{
			lastBookcaseAnimatedOn = lastBookcaseClick;
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}
		String message = event.getMessage();
		if (lastBookcaseAnimatedOn != null && message.equals(NOTHING_FOUND))
		{
			observe(lastBookcaseAnimatedOn, null);
			lastBookcaseAnimatedOn = null;
		}
		if (message.contains(BOOKS_SHIFTED))
		{
			log.debug("Library books shifted; resetting layout");
			tracker.reset();
			dirty = true;
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() == InventoryID.INV)
		{
			updateInventory();
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		if (Customer.byNpcId(event.getNpc().getId()) != null)
		{
			customerNpcs.add(event.getNpc());
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		customerNpcs.remove(event.getNpc());
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint loc = player.getWorldLocation();
		boolean nowInLibrary = loc.getRegionID() == LibraryData.REGION_ID && loc.getPlane() <= 2;
		if (nowInLibrary != inLibrary)
		{
			inLibrary = nowInLibrary;
			dirty = true;
		}
		if (!inLibrary)
		{
			return;
		}

		checkSearchResult();
		checkCustomerDialog();

		RouteService.Settings settings = currentSettings();
		if (!settings.equals(lastSettings))
		{
			lastSettings = settings;
			dirty = true;
		}
		if (tracker.getVersion() != lastTrackerVersion)
		{
			lastTrackerVersion = tracker.getVersion();
			dirty = true;
		}

		int node = nodeOf(loc);
		if (dirty)
		{
			dirty = false;
			Layout layout = tracker.solved();
			routeService.update(settings, layout, playerState(node));
		}

		if (hitCountsVersion != tracker.getVersion())
		{
			hitCountsVersion = tracker.getVersion();
			bookcaseHitCounts = tracker.solved() == null ? tracker.bookcaseHitCounts() : new int[0];
		}

		RouteService.Snapshot snapshot = routeService.getSnapshot();
		if (node != lastPlayerNode || snapshot != lastSnapshot)
		{
			lastPlayerNode = node;
			lastSnapshot = snapshot;
			playerLegPath = computePlayerLeg(snapshot, node);
		}
	}

	private void checkSearchResult()
	{
		if (lastBookcaseAnimatedOn == null)
		{
			return;
		}
		Widget find = client.getWidget(InterfaceID.Objectbox.ITEM);
		if (find != null)
		{
			Book book = Book.byItemId(find.getItemId());
			if (book != null)
			{
				observe(lastBookcaseAnimatedOn, book);
				lastBookcaseAnimatedOn = null;
			}
		}
	}

	private void checkCustomerDialog()
	{
		Widget head = client.getWidget(InterfaceID.ChatLeft.HEAD);
		Customer customer = head == null ? null : Customer.byNpcId(head.getModelId());
		Widget textWidget = customer == null ? null : client.getWidget(InterfaceID.ChatLeft.TEXT);
		if (textWidget == null || textWidget.getText() == null)
		{
			lastDialogKey = null;
			return;
		}
		String text = textWidget.getText();
		String key = customer.name() + '|' + text;
		if (key.equals(lastDialogKey))
		{
			return;
		}
		lastDialogKey = key;

		Matcher m = BOOK_EXTRACTOR.matcher(text);
		if (m.find())
		{
			String name = TAG_MATCHER.matcher(m.group(1).replace("<br>", " ")).replaceAll("");
			Book book = Book.byDialogName(name);
			if (book == null)
			{
				log.debug("Unrecognised library book '{}'", name);
				return;
			}
			requestCustomer = customer;
			requestBook = book;
			dirty = true;
		}
		else if (text.contains("You can have this other book") || text.contains("please accept a token of my thanks.")
			|| text.contains("Thanks, I'll get on with reading it."))
		{
			requestCustomer = null;
			requestBook = null;
			lastHelped = customer;
			recordDelivery();
			dirty = true;
		}
		else if (text.contains("for finding my book") || text.contains("for finding the book"))
		{
			// Spoken by the customer helped most recently; they won't give a new request yet.
			lastHelped = customer;
			dirty = true;
		}
	}

	private void recordDelivery()
	{
		Instant now = Instant.now();
		if (firstDelivery == null)
		{
			firstDelivery = now;
		}
		lastDelivery = now;
		deliveries++;
	}

	/** Books per hour measured since the first delivery this session, or -1 if too few deliveries. */
	double sessionBooksPerHour()
	{
		if (deliveries < 3 || firstDelivery == null)
		{
			return -1;
		}
		double hours = Duration.between(firstDelivery, lastDelivery).toMillis() / 3_600_000.0;
		return hours <= 0 ? -1 : (deliveries - 1) / hours;
	}

	private void observe(WorldPoint point, Book book)
	{
		int slot = LibraryData.slotAt(point.getX(), point.getY(), point.getPlane());
		if (slot < 0)
		{
			return;
		}
		if (tracker.observe(slot, book, inventoryMask))
		{
			dirty = true;
		}
	}

	private void updateInventory()
	{
		ItemContainer inv = client.getItemContainer(InventoryID.INV);
		int mask = 0;
		if (inv != null)
		{
			for (Item item : inv.getItems())
			{
				Book book = Book.byItemId(item.getId());
				if (book != null)
				{
					mask |= book.bit();
				}
			}
		}
		if (mask != inventoryMask)
		{
			inventoryMask = mask;
			dirty = true;
		}
	}

	private RouteService.Settings currentSettings()
	{
		int agility = 0;
		if (config.useRailings())
		{
			// Only the thresholds matter; bucket the level so levelling up doesn't re-solve needlessly.
			int level = client.getRealSkillLevel(Skill.AGILITY);
			agility = level >= 62 ? 62 : level >= 52 ? 52 : 0;
		}
		MovementSettings movement = new MovementSettings(config.running(), config.stairTicks(), config.railingTicks(), agility);
		return new RouteService.Settings(movement, config.searchTicks(), config.solverThreads());
	}

	private PlayerState playerState(int node)
	{
		int request = requestBook != null && requestBook.isRequestable() ? requestBook.ordinal() : -1;
		return new PlayerState(
			node,
			inventoryMask & Book.ALL_REQUESTABLE,
			request >= 0 && requestCustomer != null ? requestCustomer.ordinal() : -1,
			request >= 0 && requestCustomer != null ? request : -1,
			lastHelped == null ? -1 : lastHelped.ordinal());
	}

	private static int[] computePlayerLeg(RouteService.Snapshot snapshot, int node)
	{
		if (snapshot == null || snapshot.getGraph() == null || node < 0 || snapshot.getPlan().getStops().isEmpty())
		{
			return new int[0];
		}
		Plan.Stop first = snapshot.getPlan().getStops().get(0);
		DistanceField field = RouteService.fieldFor(snapshot.getGraph(), first);
		return RouteService.trace(field, node);
	}

	/** Nav graph node for a world point, or -1 outside the library region. */
	static int nodeOf(WorldPoint p)
	{
		int lx = p.getX() - LibraryData.REGION_BASE_X;
		int ly = p.getY() - LibraryData.REGION_BASE_Y;
		if (lx < 0 || ly < 0 || lx >= 64 || ly >= 64 || p.getPlane() < 0 || p.getPlane() > 3)
		{
			return -1;
		}
		return p.getPlane() * 4096 + ly * 64 + lx;
	}

	Set<NPC> getCustomerNpcsView()
	{
		return Collections.unmodifiableSet(customerNpcs);
	}

	Client getClient()
	{
		return client;
	}
}
