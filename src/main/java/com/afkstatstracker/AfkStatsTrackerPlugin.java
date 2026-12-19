package com.afkstatstracker;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Point;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;

@Slf4j
@PluginDescriptor(
	name = "AFK Stats Tracker",
	description = "Tracks click consistency, interval, and distance during AFK sessions",
	tags = {"afk", "stats", "tracker", "clicks"}
)
public class AfkStatsTrackerPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private KeyManager keyManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private AfkStatsTrackerConfig config;

	@Inject
	private Gson gson;

	private MouseClickCounterListener mouseListener;
	private MouseAdapter unifiedMouseListener;
	private AutoTrackLog autoTrackLog;
	private TimelineSelectionModel selectionModel;

	private AfkStatsTrackerPanel panel;
	private NavigationButton navButton;

	private TimelinePopupWindow popupWindow;
	private TimelinePanel popupTimelinePanel;
	private TimelineFrame standaloneFrame;
	private TimelinePanel standaloneTimelinePanel;

	private long startTime;
	private long endTime;
	private volatile boolean isTracking = false;
	private volatile boolean loggedIn = false;

	private SessionHistoryManager sessionHistoryManager;

	private final HotkeyListener timelineHotkey = new HotkeyListener(() -> config.openTimelineKey())
	{
		@Override
		public void hotkeyPressed()
		{
			toggleTimelineDefault();
		}
	};

	private final KeyListener escapeListener = new EscapeCloseListener();

	private class EscapeCloseListener extends KeyAdapter implements KeyListener
	{
		@Override
		public void keyPressed(KeyEvent e)
		{
			TimelinePopupWindow open = popupWindow;
			if (e.getKeyCode() == KeyEvent.VK_ESCAPE && open != null && open.isOpen())
			{
				e.consume();
				SwingUtilities.invokeLater(open::close);
			}
		}

		@Override
		public boolean isEnabledOnLoginScreen()
		{
			return true;
		}
	}

	@Provides
	AfkStatsTrackerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(AfkStatsTrackerConfig.class);
	}

	static void seedDemoSession(AutoTrackLog log, long now)
	{
		long start = now - 3 * 60 * 60_000L;
		for (int i = 0; i < 21_600; i++)
		{
			log.recordClick(start + i * 500L, i % 800, 1, 800, 600);
		}
	}

	@Override
	protected void startUp() throws Exception
	{
		SessionHistoryManager.ConfigStorage storage = new SessionHistoryManager.ConfigStorage()
		{
			private static final String CONFIG_KEY = "sessionHistory";

			@Override
			public String load()
			{
				return configManager.getConfiguration(AfkStatsTrackerConfig.GROUP, CONFIG_KEY);
			}

			@Override
			public void save(String json)
			{
				configManager.setConfiguration(AfkStatsTrackerConfig.GROUP, CONFIG_KEY, json);
			}
		};
		sessionHistoryManager = new SessionHistoryManager(storage, gson);

		loggedIn = client.getGameState() == GameState.LOGGED_IN;
		long now = System.currentTimeMillis();
		autoTrackLog = new AutoTrackLog(now);
		if (Boolean.getBoolean("afkStatsTracker.demoSession"))
		{
			seedDemoSession(autoTrackLog, now);
		}
		autoTrackLog.setLoggedIn(loggedIn, now);
		selectionModel = new TimelineSelectionModel();
		mouseListener = new MouseClickCounterListener();

		unifiedMouseListener = new MouseAdapter()
		{
			@Override
			public MouseEvent mousePressed(MouseEvent mouseEvent)
			{
				if (isTracking && mouseListener != null)
				{
					mouseListener.mousePressed(mouseEvent);
				}
				if (config != null && config.autoTrack() && loggedIn && autoTrackLog != null)
				{
					int cw = mouseEvent.getComponent() != null ? mouseEvent.getComponent().getWidth() : 0;
					int ch = mouseEvent.getComponent() != null ? mouseEvent.getComponent().getHeight() : 0;
					autoTrackLog.recordClick(System.currentTimeMillis(), mouseEvent.getX(), mouseEvent.getY(), cw, ch);
				}
				return mouseEvent;
			}
		};

		mouseManager.registerMouseListener(unifiedMouseListener);
		keyManager.registerKeyListener(escapeListener);
		keyManager.registerKeyListener(timelineHotkey);

		log.info("AFK Stats Tracker plugin started!");

		panel = new AfkStatsTrackerPanel(this, sessionHistoryManager, gson);

		navButton = NavigationButton.builder()
			.tooltip("AFK Stats Tracker")
			.icon(ImageUtil.loadImageResource(getClass(), "icon.png"))
			.priority(Integer.MAX_VALUE)
			.panel(panel)
			.build();

		clientToolbar.addNavigation(navButton);
	}

	@Override
	protected void shutDown() throws Exception
	{
		log.info("AFK Stats Tracker plugin stopped!");

		clientToolbar.removeNavigation(navButton);

		if (unifiedMouseListener != null)
		{
			mouseManager.unregisterMouseListener(unifiedMouseListener);
			unifiedMouseListener = null;
		}
		keyManager.unregisterKeyListener(escapeListener);
		keyManager.unregisterKeyListener(timelineHotkey);

		isTracking = false;
		mouseListener = null;

		if (panel != null)
		{
			panel.stopTimer();
		}

		final TimelinePopupWindow closingPopup = popupWindow;
		final TimelinePanel closingPopupPanel = popupTimelinePanel;
		final TimelineFrame closingFrame = standaloneFrame;
		final TimelinePanel closingFramePanel = standaloneTimelinePanel;
		popupWindow = null;
		popupTimelinePanel = null;
		standaloneFrame = null;
		standaloneTimelinePanel = null;

		SwingUtilities.invokeLater(() -> {
			if (closingPopup != null)
			{
				closingPopup.dispose();
			}
			if (closingPopupPanel != null)
			{
				closingPopupPanel.disposePanel();
			}
			if (closingFrame != null)
			{
				closingFrame.dispose();
			}
			if (closingFramePanel != null)
			{
				closingFramePanel.disposePanel();
			}
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		boolean nowLoggedIn = event.getGameState() == GameState.LOGGED_IN;
		if (nowLoggedIn != loggedIn)
		{
			loggedIn = nowLoggedIn;
			if (autoTrackLog != null)
			{
				autoTrackLog.setLoggedIn(loggedIn, System.currentTimeMillis());
			}
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!AfkStatsTrackerConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		if ("popupBounds".equals(event.getKey()))
		{
			SwingUtilities.invokeLater(() -> {
				if (popupWindow != null)
				{
					popupWindow.restore(config.popupBounds());
				}
			});
		}
		else if ("autoTrack".equals(event.getKey()))
		{
			SwingUtilities.invokeLater(() -> {
				if (panel != null)
				{
					panel.updateStats();
				}
				if (popupTimelinePanel != null)
				{
					popupTimelinePanel.refresh();
				}
				if (standaloneTimelinePanel != null)
				{
					standaloneTimelinePanel.refresh();
				}
			});
		}
	}

	public void toggleTimelineDefault()
	{
		if (config != null && config.openInWindow())
		{
			toggleStandaloneWindow();
		}
		else
		{
			toggleTimelinePopup();
		}
	}

	public void toggleTimelinePopup()
	{
		SwingUtilities.invokeLater(() -> {
			ensurePopupCreated();
			if (popupWindow != null)
			{
				popupWindow.toggle();
			}
		});
	}

	public void openTimelinePopup()
	{
		SwingUtilities.invokeLater(() -> {
			ensurePopupCreated();
			if (popupWindow != null)
			{
				popupWindow.open();
			}
		});
	}

	public void toggleStandaloneWindow()
	{
		SwingUtilities.invokeLater(() -> {
			if (standaloneFrame != null)
			{
				closeStandaloneWindow();
				return;
			}
			openStandaloneWindow();
		});
	}

	private void popOutFromPopup()
	{
		if (popupWindow != null)
		{
			popupWindow.close();
		}
		if (standaloneFrame != null)
		{
			standaloneFrame.toFront();
			standaloneFrame.requestFocus();
		}
		else
		{
			openStandaloneWindow();
		}
	}

	private void ensurePopupCreated()
	{
		if (popupWindow != null || autoTrackLog == null)
		{
			return;
		}
		popupTimelinePanel = new TimelinePanel(
			autoTrackLog,
			selectionModel,
			this::isAutoTrackEnabled,
			this::isLoggedIn,
			() -> client != null ? client.getCanvasWidth() : 0,
			() -> client != null ? client.getCanvasHeight() : 0,
			this::saveTimelineSession,
			this::uploadSession,
			this::clearAutoTrackData,
			true,
			this::popOutFromPopup,
			() -> {
				if (popupWindow != null)
				{
					popupWindow.toggleMaximised();
				}
			},
			() -> {
				if (popupWindow != null)
				{
					popupWindow.close();
				}
			}
		);
		popupWindow = new TimelinePopupWindow(
			client,
			popupTimelinePanel,
			config != null ? config.popupBounds() : "",
			bounds -> configManager.setConfiguration(AfkStatsTrackerConfig.GROUP, "popupBounds", bounds),
			key -> config != null && config.openTimelineKey().matches(key),
			popupTimelinePanel::startLiveUpdates,
			popupTimelinePanel::stopLiveUpdates
		);
	}

	private void openStandaloneWindow()
	{
		if (autoTrackLog == null)
		{
			return;
		}
		standaloneTimelinePanel = new TimelinePanel(
			autoTrackLog,
			selectionModel,
			this::isAutoTrackEnabled,
			this::isLoggedIn,
			() -> client != null ? client.getCanvasWidth() : 0,
			() -> client != null ? client.getCanvasHeight() : 0,
			this::saveTimelineSession,
			this::uploadSession,
			this::clearAutoTrackData,
			false,
			null,
			null,
			null
		);
		standaloneFrame = new TimelineFrame(standaloneTimelinePanel, this::onStandaloneClosed);
		standaloneTimelinePanel.startLiveUpdates();
		standaloneFrame.setVisible(true);
	}

	private void closeStandaloneWindow()
	{
		TimelineFrame closing = standaloneFrame;
		standaloneFrame = null;
		TimelinePanel closingPanel = standaloneTimelinePanel;
		standaloneTimelinePanel = null;
		if (closingPanel != null)
		{
			closingPanel.disposePanel();
		}
		if (closing != null)
		{
			closing.dispose();
		}
	}

	private void onStandaloneClosed()
	{
		standaloneFrame = null;
		TimelinePanel closingPanel = standaloneTimelinePanel;
		standaloneTimelinePanel = null;
		if (closingPanel != null)
		{
			closingPanel.disposePanel();
		}
	}

	public void saveTimelineSession(Session session)
	{
		sessionHistoryManager.addSession(session);
		SwingUtilities.invokeLater(() -> {
			if (panel != null)
			{
				panel.refreshHistoryPanel();
			}
		});
	}

	public void uploadSession(Session session)
	{
		LinkBrowser.browse(SessionExportUrl.buildSubmitUrl(session, gson));
	}

	public void clearAutoTrackData()
	{
		if (autoTrackLog != null)
		{
			autoTrackLog.clear(System.currentTimeMillis(), loggedIn);
		}
		if (selectionModel != null)
		{
			selectionModel.resetToFull();
		}
		SwingUtilities.invokeLater(() -> {
			if (panel != null)
			{
				panel.updateStats();
			}
		});
	}

	public boolean isAutoTrackEnabled()
	{
		return config != null && config.autoTrack();
	}

	public boolean isLoggedIn()
	{
		return loggedIn;
	}

	public int getAutoTrackClickCount()
	{
		return autoTrackLog != null ? autoTrackLog.getClickCount() : 0;
	}

	public long getAutoTrackElapsedMs()
	{
		if (autoTrackLog == null || autoTrackLog.isEmpty())
		{
			return 0L;
		}
		return Math.max(0L, System.currentTimeMillis() - autoTrackLog.getFirstClickTime());
	}

	public void startSession()
	{
		if (isTracking)
		{
			return;
		}

		mouseListener.resetMouseClickCounterListener();
		startTime = System.currentTimeMillis();
		isTracking = true;
	}

	public void stopSession()
	{
		if (!isTracking)
		{
			return;
		}

		isTracking = false;
		endTime = System.currentTimeMillis();
		String id = UUID.randomUUID().toString();
		SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");
		String name = "Session " + dateFormat.format(new Date(startTime));

		Session session = new Session(
			id,
			name,
			startTime,
			endTime,
			getClickCount(),
			getConsistency(),
			getAverageClickInterval(),
			getAverageClickDistance()
		);

		sessionHistoryManager.addSession(session);
	}

	public boolean isTracking()
	{
		return isTracking;
	}

	public long getSessionElapsedMs()
	{
		if (startTime == 0)
		{
			return 0;
		}
		if (isTracking)
		{
			return System.currentTimeMillis() - startTime;
		}
		return endTime - startTime;
	}

	public long getConsistency()
	{
		return computeConsistency(mouseListener.getClickCounter());
	}

	public long computeConsistency(List<Long> timestamps)
	{
		return SessionStatsCalculator.computeConsistency(timestamps);
	}

	public double getAverageClickInterval()
	{
		return SessionStatsCalculator.computeAverageInterval(mouseListener.getClickCounter());
	}

	public double computeAverageDistance(List<Point> points)
	{
		return SessionStatsCalculator.computeAverageDistance(points);
	}

	public double toDistancePercent(double avgPixelDist, int canvasWidth, int canvasHeight)
	{
		return SessionStatsCalculator.toDistancePercent(avgPixelDist, canvasWidth, canvasHeight);
	}

	public double getAverageClickDistance()
	{
		if (mouseListener == null || client == null)
		{
			return 0.0;
		}
		double avgPx = computeAverageDistance(mouseListener.getClickPoints());
		return toDistancePercent(avgPx, client.getCanvasWidth(), client.getCanvasHeight());
	}

	public int getClickCount()
	{
		return mouseListener.getClickCounter().size();
	}
}
