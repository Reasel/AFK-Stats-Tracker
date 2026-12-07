package com.afkstatstracker;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;

/**
 * Full timeline panel used inside both the in-game popup (TimelinePopupWindow) and the
 * standalone window (TimelineFrame). Displays the overall auto-tracked session, interactive
 * start/end markers, live stats for the selected range, and Save-to-History controls.
 */
public class TimelinePanel extends JPanel
{
	private static final Color HEADER_BG = new Color(24, 26, 30);
	private static final Color TOOLBAR_BG = new Color(30, 32, 37);
	private static final Color CARD_BG = new Color(36, 38, 44);
	private static final Color BORDER_SUBTLE = new Color(255, 255, 255, 28);
	private static final Color START_ACCENT = new Color(76, 195, 106);
	private static final Color END_ACCENT = ColorScheme.BRAND_ORANGE;

	// Explicit clean Sans-Serif fonts so controls never use RuneLite's scaled pixel font
	private static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 14);
	private static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
	private static final Font UI_BOLD_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 12);
	private static final Font SMALL_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
	private static final Font VALUE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 17);

	private final AutoTrackLog autoTrackLog;
	private final TimelineSelectionModel selectionModel;
	private final BooleanSupplier autoTrackEnabled;
	private final BooleanSupplier loggedInSupplier;
	private final IntSupplier canvasWidthSupplier;
	private final IntSupplier canvasHeightSupplier;
	private final Consumer<Session> onSaveSession;
	private final Consumer<Session> onUploadSession;
	private final Runnable onClearData;

	private final TimelineChartPanel chartPanel;
	private final JLabel overallSummaryLabel;
	private final JLabel statusBadgeLabel;
	private final JButton placeStartButton;
	private final JButton placeEndButton;
	private final JButton liveToggleButton;

	private final JLabel durationValueLabel;
	private final JLabel rangeSubtitleLabel;
	private final JLabel clicksValueLabel;
	private final JLabel consistencyValueLabel;
	private final JLabel intervalValueLabel;
	private final JLabel distanceValueLabel;

	private final JTextField sessionNameField;
	private final JButton saveButton;
	private final JButton uploadButton;
	private final JLabel feedbackLabel;

	private final SimpleDateFormat rangeFmt = new SimpleDateFormat("HH:mm:ss");
	private final SimpleDateFormat defaultNameFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");

	private final Timer refreshTimer;
	private final Timer feedbackClearTimer;
	private final Runnable logListener;
	private final Runnable selectionListener;

	private boolean userEditedName = false;
	private boolean updatingNameField = false;
	private SessionStatsCalculator.SessionStats lastStats;

	public TimelinePanel(
		AutoTrackLog autoTrackLog,
		TimelineSelectionModel selectionModel,
		BooleanSupplier autoTrackEnabled,
		BooleanSupplier loggedInSupplier,
		IntSupplier canvasWidthSupplier,
		IntSupplier canvasHeightSupplier,
		Consumer<Session> onSaveSession,
		Consumer<Session> onUploadSession,
		Runnable onClearData,
		boolean embeddedInPopup,
		Runnable onPopOut,
		Runnable onToggleMaximise,
		Runnable onClosePopup)
	{
		this.autoTrackLog = autoTrackLog;
		this.selectionModel = selectionModel;
		this.autoTrackEnabled = autoTrackEnabled;
		this.loggedInSupplier = loggedInSupplier;
		this.canvasWidthSupplier = canvasWidthSupplier;
		this.canvasHeightSupplier = canvasHeightSupplier;
		this.onSaveSession = onSaveSession;
		this.onUploadSession = onUploadSession;
		this.onClearData = onClearData;

		setFont(UI_FONT);
		setLayout(new BorderLayout(0, 0));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		// Two-row top bar so controls never crowd on smaller game windows (e.g. Fixed Classic)
		JPanel northContainer = new JPanel();
		northContainer.setLayout(new BoxLayout(northContainer, BoxLayout.Y_AXIS));

		// Row 1: Title, auto-track status, overall summary, and popup window controls
		JPanel header = new JPanel(new BorderLayout(8, 0));
		header.setBackground(HEADER_BG);
		header.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_SUBTLE),
			BorderFactory.createEmptyBorder(6, 10, 6, 8)));

		JPanel titleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
		titleLeft.setOpaque(false);
		JLabel title = new JLabel("Session Timeline");
		title.setForeground(Color.WHITE);
		title.setFont(TITLE_FONT);
		statusBadgeLabel = new JLabel();
		statusBadgeLabel.setFont(UI_BOLD_FONT);
		overallSummaryLabel = new JLabel();
		overallSummaryLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		overallSummaryLabel.setFont(UI_FONT);
		titleLeft.add(title);
		titleLeft.add(statusBadgeLabel);
		titleLeft.add(overallSummaryLabel);
		header.add(titleLeft, BorderLayout.WEST);

		if (embeddedInPopup)
		{
			JPanel windowControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
			windowControls.setOpaque(false);
			if (onPopOut != null)
			{
				JButton popOutBtn = smallButton("↗ Window", "Open timeline in a separate window");
				popOutBtn.addActionListener(e -> onPopOut.run());
				windowControls.add(popOutBtn);
			}
			if (onToggleMaximise != null)
			{
				JButton maxBtn = smallButton("□", "Maximise or restore over the game");
				maxBtn.addActionListener(e -> onToggleMaximise.run());
				windowControls.add(maxBtn);
			}
			if (onClosePopup != null)
			{
				JButton closeBtn = smallButton("×", "Close timeline (Esc)");
				closeBtn.addActionListener(e -> onClosePopup.run());
				windowControls.add(closeBtn);
			}
			header.add(windowControls, BorderLayout.EAST);
		}
		northContainer.add(header);

		// Row 2: Marker placement & zoom/live toolbar
		JPanel toolbar = new JPanel(new BorderLayout(6, 0));
		toolbar.setBackground(TOOLBAR_BG);
		toolbar.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_SUBTLE),
			BorderFactory.createEmptyBorder(5, 10, 5, 8)));

		JPanel markerTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
		markerTools.setOpaque(false);
		placeStartButton = smallButton("Set Start", "Click anywhere on the timeline to place the Start marker (or Shift+Click)");
		placeEndButton = smallButton("Set End", "Click anywhere on the timeline to place the End marker (or Ctrl+Click)");
		JButton startFirstBtn = smallButton("Start = First", "Pin Start marker to first click");
		startFirstBtn.addActionListener(e -> selectionModel.pinStartToFirst());
		JButton endNowBtn = smallButton("End = End", "Pin End marker to end of timeline");
		endNowBtn.addActionListener(e -> selectionModel.pinEndToNow());
		JButton fullBtn = smallButton("Full", "Select entire tracked session");
		fullBtn.addActionListener(e -> selectionModel.resetToFull());
		markerTools.add(placeStartButton);
		markerTools.add(placeEndButton);
		markerTools.add(startFirstBtn);
		markerTools.add(endNowBtn);
		markerTools.add(fullBtn);
		toolbar.add(markerTools, BorderLayout.WEST);

		JPanel zoomTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		zoomTools.setOpaque(false);
		liveToggleButton = smallButton("● Live: ON", "Live preview is ON — timeline grows in real time. Click to freeze at this moment.");
		JButton zoomInBtn = smallButton("+", "Zoom in (or scroll wheel up)");
		JButton zoomOutBtn = smallButton("−", "Zoom out (or scroll wheel down)");
		JButton fitAllBtn = smallButton("Fit All", "Show entire tracked session");
		JButton fitSelBtn = smallButton("Fit Sel", "Zoom to current Start–End selection");
		zoomTools.add(liveToggleButton);
		zoomTools.add(zoomInBtn);
		zoomTools.add(zoomOutBtn);
		zoomTools.add(fitAllBtn);
		zoomTools.add(fitSelBtn);
		toolbar.add(zoomTools, BorderLayout.EAST);

		northContainer.add(toolbar);
		add(northContainer, BorderLayout.NORTH);

		// Center interactive chart
		chartPanel = new TimelineChartPanel(autoTrackLog, selectionModel, this::updateModeButtons);
		add(chartPanel, BorderLayout.CENTER);

		liveToggleButton.addActionListener(e -> {
			chartPanel.setLivePreview(!chartPanel.isLivePreview());
			updateLiveToggleButton();
			refresh();
		});
		updateLiveToggleButton();

		placeStartButton.addActionListener(e -> chartPanel.setMode(
			chartPanel.getMode() == TimelineChartPanel.Mode.PLACE_START
				? TimelineChartPanel.Mode.DEFAULT
				: TimelineChartPanel.Mode.PLACE_START));
		placeEndButton.addActionListener(e -> chartPanel.setMode(
			chartPanel.getMode() == TimelineChartPanel.Mode.PLACE_END
				? TimelineChartPanel.Mode.DEFAULT
				: TimelineChartPanel.Mode.PLACE_END));
		zoomInBtn.addActionListener(e -> chartPanel.zoomBy(0.65, 0.5));
		zoomOutBtn.addActionListener(e -> chartPanel.zoomBy(1.5, 0.5));
		fitAllBtn.addActionListener(e -> chartPanel.fitAll());
		fitSelBtn.addActionListener(e -> chartPanel.fitSelection());

		// South container: selected stats strip + save bar
		JPanel southPanel = new JPanel(new BorderLayout(0, 8));
		southPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);
		southPanel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

		JPanel statsStrip = new JPanel(new GridLayout(1, 5, 6, 0));
		statsStrip.setOpaque(false);

		durationValueLabel = new JLabel("0s");
		rangeSubtitleLabel = new JLabel(" ");
		clicksValueLabel = new JLabel("0");
		consistencyValueLabel = new JLabel("0");
		intervalValueLabel = new JLabel("0 ms");
		distanceValueLabel = new JLabel("0.0%");

		statsStrip.add(buildStatCard("Selected Length", durationValueLabel, rangeSubtitleLabel));
		statsStrip.add(buildStatCard("Clicks", clicksValueLabel, null));
		statsStrip.add(buildStatCard("Consistency", consistencyValueLabel, null));
		statsStrip.add(buildStatCard("Avg Interval", intervalValueLabel, null));
		statsStrip.add(buildStatCard("Avg Distance", distanceValueLabel, null));

		southPanel.add(statsStrip, BorderLayout.NORTH);

		// Bottom save & clear bar
		JPanel actionBar = new JPanel(new BorderLayout(8, 0));
		actionBar.setOpaque(false);

		JLabel namePrompt = new JLabel("Session name:");
		namePrompt.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		namePrompt.setFont(UI_FONT);
		actionBar.add(namePrompt, BorderLayout.WEST);

		sessionNameField = new JTextField();
		sessionNameField.setFont(UI_FONT);
		sessionNameField.setToolTipText("Name for the saved standalone session");
		sessionNameField.setPreferredSize(new Dimension(180, 28));
		TimelinePopupWindow.typable(sessionNameField);
		sessionNameField.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				onNameTyped();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				onNameTyped();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				onNameTyped();
			}
		});
		sessionNameField.addActionListener(e -> saveCurrentSelection());
		actionBar.add(sessionNameField, BorderLayout.CENTER);

		saveButton = new JButton("Save Session");
		saveButton.setFont(UI_BOLD_FONT);
		saveButton.setFocusable(false);
		saveButton.addActionListener(e -> saveCurrentSelection());

		uploadButton = smallButton("Upload ↗", "Open the AFK Stats site with this selected session prefilled for submission");
		uploadButton.setFont(UI_BOLD_FONT);
		uploadButton.setForeground(END_ACCENT);
		uploadButton.addActionListener(e -> uploadCurrentSelection());

		feedbackLabel = new JLabel("");
		feedbackLabel.setForeground(START_ACCENT);
		feedbackLabel.setFont(UI_BOLD_FONT);

		JButton clearBtn = smallButton("Clear Data", "Clear all in-memory auto-tracked data");
		clearBtn.addActionListener(e -> confirmClear());

		JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
		rightActions.setOpaque(false);
		rightActions.add(feedbackLabel);
		rightActions.add(saveButton);
		rightActions.add(uploadButton);
		rightActions.add(clearBtn);
		actionBar.add(rightActions, BorderLayout.EAST);

		southPanel.add(actionBar, BorderLayout.SOUTH);
		add(southPanel, BorderLayout.SOUTH);

		feedbackClearTimer = new Timer(2500, e -> feedbackLabel.setText(""));
		feedbackClearTimer.setRepeats(false);

		refreshTimer = new Timer(1000, e -> {
			if (chartPanel.isLivePreview())
			{
				refresh();
			}
		});
		refreshTimer.setRepeats(true);

		logListener = () -> SwingUtilities.invokeLater(() -> {
			if (chartPanel.isLivePreview())
			{
				refresh();
			}
			else
			{
				updateHeaderStatusOnly();
			}
		});
		selectionListener = () -> SwingUtilities.invokeLater(this::refresh);
		autoTrackLog.addListener(logListener);
		selectionModel.addListener(selectionListener);

		refresh();
	}

	public void startLiveUpdates()
	{
		refresh();
		if (!refreshTimer.isRunning())
		{
			refreshTimer.start();
		}
	}

	public void stopLiveUpdates()
	{
		if (refreshTimer.isRunning())
		{
			refreshTimer.stop();
		}
	}

	public void disposePanel()
	{
		stopLiveUpdates();
		feedbackClearTimer.stop();
		autoTrackLog.removeListener(logListener);
		selectionModel.removeListener(selectionListener);
	}

	private void updateLiveToggleButton()
	{
		if (chartPanel.isLivePreview())
		{
			liveToggleButton.setText("● Live: ON");
			liveToggleButton.setToolTipText("Live preview is ON — chart grows in real time. Click to freeze the view at this moment.");
			styleModeButton(liveToggleButton, true, START_ACCENT);
		}
		else
		{
			String frozenAt = rangeFmt.format(new Date(chartPanel.getEffectiveNowMs()));
			liveToggleButton.setText("⏸ Live: OFF");
			liveToggleButton.setToolTipText("View frozen at " + frozenAt + " (auto-tracking still records in background). Click to resume live updates.");
			styleModeButton(liveToggleButton, true, END_ACCENT);
		}
	}

	private void updateHeaderStatusOnly()
	{
		boolean enabled = autoTrackEnabled.getAsBoolean();
		boolean loggedIn = loggedInSupplier.getAsBoolean();
		if (!enabled)
		{
			statusBadgeLabel.setText("● Off");
			statusBadgeLabel.setForeground(Color.GRAY);
		}
		else if (loggedIn)
		{
			statusBadgeLabel.setText("● Recording");
			statusBadgeLabel.setForeground(START_ACCENT);
		}
		else
		{
			statusBadgeLabel.setText("● Logged out");
			statusBadgeLabel.setForeground(END_ACCENT);
		}

		long effectiveNow = chartPanel.getEffectiveNowMs();
		List<ClickRecord> visibleClicks = chartPanel.isLivePreview()
			? autoTrackLog.getClicks()
			: autoTrackLog.getClicksInRange(Long.MIN_VALUE, effectiveNow);
		long domainStart = Math.min(autoTrackLog.getTrackingStartTime(), autoTrackLog.getFirstClickTime());
		long firstRef = visibleClicks.isEmpty() ? domainStart : visibleClicks.get(0).getTimestamp();
		long span = visibleClicks.isEmpty() ? 0L : Math.max(0L, effectiveNow - firstRef);

		if (chartPanel.isLivePreview())
		{
			overallSummaryLabel.setText(String.format(
				"Overall: %d clicks · %s",
				visibleClicks.size(),
				DurationFormatter.format(span)));
		}
		else
		{
			overallSummaryLabel.setText(String.format(
				"Frozen %s: %d clicks · %s",
				rangeFmt.format(new Date(effectiveNow)),
				visibleClicks.size(),
				DurationFormatter.format(span)));
		}
	}

	public void refresh()
	{
		updateHeaderStatusOnly();

		long effectiveNow = chartPanel.getEffectiveNowMs();
		List<ClickRecord> visibleClicks = chartPanel.isLivePreview()
			? autoTrackLog.getClicks()
			: autoTrackLog.getClicksInRange(Long.MIN_VALUE, effectiveNow);
		long domainStart = Math.min(autoTrackLog.getTrackingStartTime(), autoTrackLog.getFirstClickTime());
		long firstRef = visibleClicks.isEmpty() ? domainStart : visibleClicks.get(0).getTimestamp();

		long selStart = selectionModel.resolveStartMs(firstRef, effectiveNow);
		long selEnd = selectionModel.resolveEndMs(firstRef, effectiveNow);
		List<ClickRecord> slice = autoTrackLog.getClicksInRange(selStart, Math.min(selEnd, effectiveNow));

		lastStats = SessionStatsCalculator.computeStats(
			slice,
			selStart,
			selEnd,
			canvasWidthSupplier != null ? canvasWidthSupplier.getAsInt() : 0,
			canvasHeightSupplier != null ? canvasHeightSupplier.getAsInt() : 0);

		durationValueLabel.setText(DurationFormatter.format(lastStats.getDurationMs()));
		rangeSubtitleLabel.setText(rangeFmt.format(new Date(selStart)) + " – " + rangeFmt.format(new Date(selEnd)));
		clicksValueLabel.setText(String.valueOf(lastStats.getClickCount()));
		consistencyValueLabel.setText(String.valueOf(lastStats.getConsistencyScore()));
		intervalValueLabel.setText(formatInterval(lastStats.getAvgInterval()));
		distanceValueLabel.setText(String.format("%.1f%%", lastStats.getAvgDistancePercent()));

		boolean canSave = lastStats.getClickCount() > 0 && lastStats.getEndTime() >= lastStats.getStartTime();
		saveButton.setEnabled(canSave);
		saveButton.setToolTipText(canSave
			? "Save the selected Start–End range as a standalone session in Session History"
			: "Select a range containing at least one click to save");
		uploadButton.setEnabled(canSave);
		uploadButton.setToolTipText(canSave
			? "Open the AFK Stats site with this selected session prefilled for submission"
			: "Select a range containing at least one click to upload");

		if (!userEditedName)
		{
			updatingNameField = true;
			sessionNameField.setText("Session " + defaultNameFmt.format(new Date(selStart)));
			updatingNameField = false;
		}

		chartPanel.repaint();
	}

	private void onNameTyped()
	{
		if (!updatingNameField)
		{
			userEditedName = !sessionNameField.getText().trim().isEmpty();
		}
	}

	private Session buildSelectedSession()
	{
		if (lastStats == null || lastStats.getClickCount() <= 0)
		{
			return null;
		}
		String name = sessionNameField.getText().trim();
		if (name.isEmpty())
		{
			name = "Session " + defaultNameFmt.format(new Date(lastStats.getStartTime()));
		}
		return lastStats.toSession(name);
	}

	private void saveCurrentSelection()
	{
		Session saved = buildSelectedSession();
		if (saved == null)
		{
			return;
		}
		if (onSaveSession != null)
		{
			onSaveSession.accept(saved);
		}
		userEditedName = false;
		feedbackLabel.setText("Saved!");
		feedbackClearTimer.restart();
		refresh();
	}

	private void uploadCurrentSelection()
	{
		Session session = buildSelectedSession();
		if (session == null)
		{
			return;
		}
		if (onUploadSession != null)
		{
			onUploadSession.accept(session);
		}
		feedbackLabel.setText("Opening site...");
		feedbackClearTimer.restart();
	}

	private void confirmClear()
	{
		if (autoTrackLog.isEmpty())
		{
			return;
		}
		Window owner = SwingUtilities.getWindowAncestor(this);
		if (owner instanceof JWindow && owner.getOwner() != null)
		{
			owner = owner.getOwner();
		}
		int choice = JOptionPane.showConfirmDialog(
			owner,
			"Clear all " + autoTrackLog.getClickCount() + " auto-tracked clicks? Saved sessions in history will not be affected.",
			"Clear Auto-Tracked Data",
			JOptionPane.YES_NO_OPTION);
		if (choice == JOptionPane.YES_OPTION && onClearData != null)
		{
			userEditedName = false;
			onClearData.run();
			chartPanel.setLivePreview(true);
			updateLiveToggleButton();
			chartPanel.fitAll();
			refresh();
		}
	}

	private void updateModeButtons(TimelineChartPanel.Mode mode)
	{
		styleModeButton(placeStartButton, mode == TimelineChartPanel.Mode.PLACE_START, START_ACCENT);
		styleModeButton(placeEndButton, mode == TimelineChartPanel.Mode.PLACE_END, END_ACCENT);
	}

	private static void styleModeButton(JButton button, boolean active, Color accent)
	{
		if (active)
		{
			button.setForeground(accent);
			button.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(accent),
				BorderFactory.createEmptyBorder(3, 7, 3, 7)));
		}
		else
		{
			button.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			button.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(BORDER_SUBTLE),
				BorderFactory.createEmptyBorder(3, 7, 3, 7)));
		}
	}

	private static JButton smallButton(String text, String tooltip)
	{
		JButton btn = new JButton(text);
		btn.setFocusable(false);
		btn.setMargin(new Insets(2, 7, 2, 7));
		btn.setFont(UI_FONT);
		btn.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		btn.setBackground(new Color(40, 42, 48));
		btn.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(BORDER_SUBTLE),
			BorderFactory.createEmptyBorder(3, 7, 3, 7)));
		btn.setToolTipText(tooltip);
		return btn;
	}

	private static JPanel buildStatCard(String title, JLabel valueLabel, JLabel subtitleLabel)
	{
		JPanel card = new JPanel(new BorderLayout(0, 2));
		card.setBackground(CARD_BG);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(BORDER_SUBTLE),
			BorderFactory.createEmptyBorder(6, 9, 6, 9)));

		JLabel titleLbl = new JLabel(title);
		titleLbl.setForeground(new Color(165, 170, 180));
		titleLbl.setFont(SMALL_FONT);
		card.add(titleLbl, BorderLayout.NORTH);

		valueLabel.setForeground(Color.WHITE);
		valueLabel.setFont(VALUE_FONT);
		card.add(valueLabel, BorderLayout.CENTER);

		if (subtitleLabel != null)
		{
			subtitleLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			subtitleLabel.setFont(SMALL_FONT);
			card.add(subtitleLabel, BorderLayout.SOUTH);
		}
		return card;
	}

	private static String formatInterval(double ms)
	{
		if (ms >= 10_000.0)
		{
			return String.format("%.1fs", ms / 1000.0);
		}
		return String.format("%.0f ms", ms);
	}
}
