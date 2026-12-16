package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.InventoryAdvice;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.LayoutMemory;
import com.fastarceuuslibrary.core.LayoutTracker;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.RequestTracker;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.CollisionGrid;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.plan.Plan;
import com.fastarceuuslibrary.core.plan.Planner;
import com.fastarceuuslibrary.core.plan.PlayerState;
import com.google.inject.Provides;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Fast Arceuus Library",
	description = "Optimal book-collection routes for the Arceuus Library: which books to grab, in what order, and when to restock",
	tags = {"arceuus", "kourend", "library", "magic", "runecraft", "route", "books"},
	// Both draw on the same bookcases and customers. RuneLite turns Kourend Library off while this
	// plugin is on, and turns this one off if Kourend Library is switched back on (D-020).
	conflicts = {"Kourend Library"}
)
public class FastArceuusLibraryPlugin extends Plugin
{
	/** RS-profile config key holding {@link RequestTracker#serialize()}. */
	private static final String REQUEST_STATE_KEY = "requestState";
	/** Config key holding {@link LayoutMemory#serialize()}. Layouts are per world, not per account. */
	private static final String LAYOUT_MEMORY_KEY = "layoutMemory";
	private static final String NOTHING_FOUND = "You don't find anything useful here.";
	private static final String BOOKS_SHIFTED = "You hear the shifting of books due to a mysterious force";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	@Getter(AccessLevel.PACKAGE)
	private FastArceuusLibraryConfig config;

	@Inject
	private RouteOverlay routeOverlay;

	@Inject
	private RouteMinimapOverlay minimapOverlay;

	@Inject
	private RouteInfoOverlay infoOverlay;

	@Inject
	private InventoryAdviceOverlay inventoryOverlay;

	@Getter(AccessLevel.PACKAGE)
	private final LayoutTracker tracker = new LayoutTracker();
	@Getter(AccessLevel.PACKAGE)
	private final LayoutMemory layoutMemory = new LayoutMemory();
	private boolean loggedOut = true;

	@Getter(AccessLevel.PACKAGE)
	private RouteService routeService;

	@Getter(AccessLevel.PACKAGE)
	private final Set<NPC> customerNpcs = new HashSet<>();
	/** Node each customer stands on, by index, -1 if not in view. */
	private int[] customerNodes = noCustomers();

	// Player state
	@Getter(AccessLevel.PACKAGE)
	private int inventoryMask;
	@Getter(AccessLevel.PACKAGE)
	private final RequestTracker requests = new RequestTracker();
	private String savedRequestState;
	private WorldPoint lastBookcaseClick;
	private WorldPoint lastBookcaseAnimatedOn;
	private String lastDialogKey;
	/** The active request came while its book was held, so the game hands it over in that conversation. */
	private boolean requestHeldWhenAsked;
	private int lastWorld = -1;

	// Inventory advice, recomputed every tick in the library
	@Getter(AccessLevel.PACKAGE)
	private volatile InventoryAdvice.Reading reading = InventoryAdvice.Reading.NONE;
	/** Inventory slot of the potion to drink, or -1. */
	@Getter(AccessLevel.PACKAGE)
	private volatile int potionSlot = -1;
	private final InventoryAdvice.PotionLatch potionLatch = new InventoryAdvice.PotionLatch();
	/** Out fetching books: set when the route has a bookcase to search, cleared on talking to a customer. */
	private boolean onTrip;

	// Session statistics
	@Getter(AccessLevel.PACKAGE)
	private int deliveries;
	private Instant firstDelivery;
	private Instant lastDelivery;

	// Derived state for overlays
	@Getter(AccessLevel.PACKAGE)
	private boolean inLibrary;
	private int[] playerLegPath = new int[0];
	@Getter(AccessLevel.PACKAGE)
	private volatile int[] bookcaseHitCounts = new int[0];
	@Getter(AccessLevel.PACKAGE)
	private volatile int[] searchedBookcases = new int[0];
	private int lastPlayerNode = -1;
	private RouteService.Snapshot lastSnapshot;
	private MovementSettings lastSettings;
	private int lastTrackerVersion = -1;
	private volatile boolean dirty = true;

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
		overlayManager.add(inventoryOverlay);
		dirty = true;
		layoutMemory.restore(configManager.getConfiguration(FastArceuusLibraryConfig.GROUP, LAYOUT_MEMORY_KEY));
		clientThread.invoke(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				updateInventory();
				loadRequests();
				lastWorld = client.getWorld();
				loggedOut = false;
				restoreLayout();
			}
		});
	}

	@Override
	protected void shutDown()
	{
		saveLayoutMemory(true);
		overlayManager.remove(routeOverlay);
		overlayManager.remove(minimapOverlay);
		overlayManager.remove(infoOverlay);
		overlayManager.remove(inventoryOverlay);
		RouteService stopped = routeService;
		stopped.shutdown();
		// RuneLite keeps a disabled plugin, so drop the solved layout and its caches. On the client
		// thread, after any frame or event still using them there.
		clientThread.invoke(() ->
		{
			if (routeService == stopped)
			{
				routeService = null;
				lastSnapshot = null;
			}
		});
		tracker.reset();
		lastWorld = -1;
		loggedOut = true;
		customerNpcs.clear();
		requests.reset();
		savedRequestState = null;
		lastBookcaseClick = null;
		lastBookcaseAnimatedOn = null;
		lastDialogKey = null;
		lastSnapshot = null;
		lastSettings = null;
		lastTrackerVersion = -1;
		playerLegPath = new int[0];
		bookcaseHitCounts = new int[0];
		searchedBookcases = new int[0];
		inLibrary = false;
		clearInventoryAdvice();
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
			saveLayoutMemory(true);
			customerNpcs.clear();
			loggedOut = true;
		}
		if (event.getGameState() == GameState.LOGGED_IN)
		{
			int world = client.getWorld();
			if (loggedOut || world != lastWorld)
			{
				// Fresh login or a new world: book locations differ per world, and may have shuffled while
				// we were away, so start from what's remembered for this world (if still trustworthy).
				// The request belongs to the player and carries over.
				tracker.reset();
				lastWorld = world;
				loggedOut = false;
				restoreLayout();
			}
			dirty = true;
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		loadRequests();
	}

	// Searches are detected the way RuneLite's Kourend Library plugin does it: the clicked bookshelf,
	// then the search animation, then the found-book item box or the "nothing useful" message.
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
			layoutMemory.shuffled(client.getWorld(), System.currentTimeMillis());
			saveLayoutMemory(false);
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
		// Writes a re-confirmed layout that was held back to limit config writes, once it's due.
		saveLayoutMemory(false);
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
			clearInventoryAdvice();
			return;
		}

		MovementSettings settings = currentSettings();
		if (!settings.equals(lastSettings))
		{
			lastSettings = settings;
			dirty = true;
		}
		int[] nodes = noCustomers();
		for (NPC npc : customerNpcs)
		{
			nodes[Customer.byNpcId(npc.getId()).ordinal()] = nodeOf(npc.getWorldLocation());
		}
		if (!Arrays.equals(nodes, customerNodes))
		{
			customerNodes = nodes;
			routeService.setCustomerNodes(nodes);
		}
		flush();
		updateInventoryAdvice();
	}

	private static int[] noCustomers()
	{
		int[] nodes = new int[Customer.COUNT];
		Arrays.fill(nodes, -1);
		return nodes;
	}

	/** Decides whether to highlight reward books and which potion to drink (see {@link InventoryAdvice}). */
	private void updateInventoryAdvice()
	{
		ItemContainer inv = client.getItemContainer(InventoryID.INV);
		Item[] items = inv == null ? new Item[0] : inv.getItems();
		int[] ids = new int[items.length];
		int used = 0;
		int rewards = 0;
		for (int i = 0; i < items.length; i++)
		{
			ids[i] = items[i].getId();
			used += ids[i] > 0 ? 1 : 0;
			rewards += ids[i] == InventoryAdvice.REWARD_BOOK ? 1 : 0;
		}

		// Books the route still picks up; a trip starts with the first bookcase to search for a book.
		int toCollect = 0;
		for (Plan.Stop s : routeService.getSnapshot().getPlan().getStops())
		{
			toCollect += s.isBookcase() ? 1 : 0;
			onTrip |= s.getType() == Plan.StopType.SEARCH;
		}

		reading = config.highlightRewardBooks()
			? InventoryAdvice.reading(rewards, InventoryAdvice.INVENTORY_SIZE - used, toCollect, onTrip)
			: InventoryAdvice.Reading.NONE;
		if (config.highlightPotions())
		{
			potionSlot = potionLatch.update(ids, client.getEnergy(), client.getVarbitValue(VarbitID.STAMINA_ACTIVE) == 1, config.drinkBelow());
		}
		else
		{
			potionLatch.reset();
			potionSlot = -1;
		}
	}

	private void clearInventoryAdvice()
	{
		reading = InventoryAdvice.Reading.NONE;
		potionSlot = -1;
		potionLatch.reset();
		onTrip = false;
	}

	/**
	 * Runs every client frame. Search results and dialogue are read here rather than once per game
	 * tick, and any change goes to the planner straight away, so the next stop appears as soon as the
	 * game shows the result instead of on the following tick.
	 */
	@Subscribe
	public void onClientTick(ClientTick tick)
	{
		if (!inLibrary)
		{
			return;
		}
		checkSearchResult();
		checkCustomerDialog();
		flush();
	}

	/** Sends the current state to the route service if anything changed since the last send. */
	private void flush()
	{
		int version = tracker.getVersion();
		if (version != lastTrackerVersion)
		{
			lastTrackerVersion = version;
			bookcaseHitCounts = tracker.solved() == null ? tracker.bookcaseHitCounts() : new int[0];
			searchedBookcases = tracker.searchedBookcases();
			dirty = true;
		}
		if (!dirty || lastSettings == null)
		{
			return;
		}
		dirty = false;
		Player player = client.getLocalPlayer();
		int node = player == null ? -1 : nodeOf(player.getWorldLocation());
		Layout solved = tracker.solved();
		routeService.update(lastSettings, solved, playerState(node),
			solved == null ? tracker.candidates() : null, solved == null ? searchedBookcases : null);
	}

	/**
	 * Path from the player to the next stop. Uses the path the planner computed with the plan when the
	 * player hasn't moved since, so a new plan is drawn the moment it's ready.
	 */
	int[] getPlayerLegPath()
	{
		RouteService.Snapshot snap = routeService.getSnapshot();
		Player player = client.getLocalPlayer();
		int node = player == null ? -1 : nodeOf(player.getWorldLocation());
		if (node != lastPlayerNode || snap != lastSnapshot)
		{
			lastPlayerNode = node;
			lastSnapshot = snap;
			PlayerState st = snap.getState();
			playerLegPath = st != null && st.getPlayerNode() == node ? snap.getFirstLeg() : computePlayerLeg(snap, node);
		}
		return playerLegPath;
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
		// At a customer: any trip out to the bookcases is over.
		onTrip = false;

		String before = requests.serialize();
		RequestTracker.Line line = requests.onDialogue(customer, text);
		if (line == RequestTracker.Line.REQUEST)
		{
			Book book = requests.getRequestBook();
			requestHeldWhenAsked = book != null && (inventoryMask & book.bit()) != 0;
		}
		log.debug("{} says ({}): {}", customer, line, RequestTracker.plainText(text));
		if (line == RequestTracker.Line.DELIVERED)
		{
			recordDelivery();
		}
		if (!before.equals(requests.serialize()))
		{
			dirty = true;
			saveRequests();
		}
	}

	private void loadRequests()
	{
		String saved = configManager.getRSProfileConfiguration(FastArceuusLibraryConfig.GROUP, REQUEST_STATE_KEY);
		requests.restore(saved);
		requestHeldWhenAsked = false;
		savedRequestState = requests.serialize();
		log.debug("Restored request state {}", savedRequestState);
		dirty = true;
	}

	private void saveRequests()
	{
		String state = requests.serialize();
		if (!state.equals(savedRequestState))
		{
			savedRequestState = state;
			configManager.setRSProfileConfiguration(FastArceuusLibraryConfig.GROUP, REQUEST_STATE_KEY, state);
		}
	}

	Book getRequestBook()
	{
		return requests.isKnown() ? requests.getRequestBook() : null;
	}

	Customer getRequestCustomer()
	{
		return requests.isKnown() ? requests.getRequestCustomer() : null;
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
		if (tracker.observe(slot, book))
		{
			dirty = true;
		}
		Layout solved = tracker.solved();
		if (book != null && solved != null && !tracker.isUnconfirmed())
		{
			// A book where the layout says: remember the layout as current as of now.
			layoutMemory.confirm(client.getWorld(), solved.id(), System.currentTimeMillis());
			saveLayoutMemory(false);
		}
	}

	/** Starts the tracker from this world's remembered layout, if it's still likely to be current. */
	private void restoreLayout()
	{
		int world = client.getWorld();
		LayoutMemory.Entry e = layoutMemory.get(world);
		LayoutMemory.Verdict verdict = LayoutMemory.judge(e, System.currentTimeMillis());
		log.debug("Remembered layout for world {}: {} -> {}", world, e, verdict);
		if (verdict != LayoutMemory.Verdict.FORGET)
		{
			tracker.assume(Layout.byId(e.getLayoutId()), verdict == LayoutMemory.Verdict.CERTAIN);
			dirty = true;
		}
	}

	/**
	 * Writes the layout memory to the config if it's due (see {@link LayoutMemory#needsSave}), or if
	 * {@code flush} and anything is unsaved, e.g. on logout.
	 */
	private void saveLayoutMemory(boolean flush)
	{
		long now = System.currentTimeMillis();
		if (layoutMemory.needsSave(now) || (flush && layoutMemory.hasUnsaved()))
		{
			configManager.setConfiguration(FastArceuusLibraryConfig.GROUP, LAYOUT_MEMORY_KEY, layoutMemory.save(now));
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

	private MovementSettings currentSettings()
	{
		int agility = 0;
		if (config.useRailings())
		{
			// Only the thresholds matter; bucket the level so levelling up doesn't re-solve needlessly.
			int level = client.getRealSkillLevel(Skill.AGILITY);
			agility = level >= 62 ? 62 : level >= 52 ? 52 : 0;
		}
		return new MovementSettings(config.running(), Timing.STAIRS, Timing.RAILING, agility);
	}

	private PlayerState playerState(int node)
	{
		Book book = requests.getRequestBook();
		Customer customer = requests.getRequestCustomer();
		boolean has = book != null && customer != null && book.isRequestable();
		Customer last = requests.getLastHelped();
		return new PlayerState(
			node,
			inventoryMask & Book.ALL_REQUESTABLE,
			has ? customer.ordinal() : -1,
			has ? book.ordinal() : -1,
			last == null ? -1 : last.ordinal(),
			requests.isKnown() ? 0 : requests.candidates(),
			customerNodes,
			has && requestHeldWhenAsked && (inventoryMask & book.bit()) != 0);
	}

	private static int[] computePlayerLeg(RouteService.Snapshot snapshot, int node)
	{
		if (snapshot == null || snapshot.getGraph() == null || node < 0 || snapshot.getPlan().getStops().isEmpty())
		{
			return new int[0];
		}
		List<Plan.Stop> first = snapshot.getPlan().getStops().subList(0, 1);
		return Planner.walk(snapshot.getGraph(), node, first, snapshot.getCustomerNodes()).get(0);
	}

	/** Nav graph node for a world point, or -1 outside the library region. */
	static int nodeOf(WorldPoint p)
	{
		int lx = p.getX() - LibraryData.REGION_BASE_X;
		int ly = p.getY() - LibraryData.REGION_BASE_Y;
		int size = CollisionGrid.SIZE;
		if (lx < 0 || ly < 0 || lx >= size || ly >= size || p.getPlane() < 0 || p.getPlane() >= CollisionGrid.PLANES)
		{
			return -1;
		}
		return (p.getPlane() * size + ly) * size + lx;
	}

	/** Chance (percent) that searching the bookcase in {@code slot} finds a book, or -1 if unknown. */
	int findChancePercent(int slot)
	{
		int[] hits = bookcaseHitCounts;
		int candidates = tracker.candidateCount();
		if (slot < 0 || slot >= hits.length || candidates <= 0)
		{
			return -1;
		}
		return (int) Math.round(100.0 * Math.min(candidates, hits[slot]) / candidates);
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
