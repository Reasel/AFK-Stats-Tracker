package com.afkstatstracker;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;

/**
 * Interactive zoomable/pannable timeline chart of auto-tracked clicks with draggable
 * Start and End session markers.
 */
public class TimelineChartPanel extends JPanel
{
	public enum Mode
	{
		DEFAULT,
		PLACE_START,
		PLACE_END
	}

	private static final int PAD_LEFT = 50;
	private static final int PAD_RIGHT = 18;
	private static final int PAD_TOP = 32;
	private static final int STRIP_HEIGHT = 12;
	private static final int PAD_BOTTOM = 28;
	private static final int HIT_RADIUS = 9;
	private static final long MIN_VIEW_SPAN_MS = 5_000L;
	private static final long MIN_DOMAIN_SPAN_MS = 10_000L;

	private static final double MIN_INTERVAL_MS = 100.0;
	private static final double MAX_INTERVAL_MS = 300_000.0;
	private static final double LOG_MIN = Math.log(MIN_INTERVAL_MS);
	private static final double LOG_MAX = Math.log(MAX_INTERVAL_MS);
	private static final long[] Y_GRID_MS = {1_000L, 5_000L, 15_000L, 60_000L, 300_000L};
	private static final String[] Y_GRID_LABELS = {"1s", "5s", "15s", "1m", "5m"};

	// Explicit vector Sans-Serif fonts so text never inherits RuneLite's scaled bitmap pixel font
	private static final Font AXIS_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
	private static final Font PAUSE_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
	private static final Font PILL_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 11);
	private static final Font TOOLTIP_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
	private static final Font HINT_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
	private static final Font MENU_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);

	private static final Color BG_COLOR = new Color(24, 26, 30);
	private static final Color PLOT_BG = new Color(30, 32, 37);
	private static final Color GRID_COLOR = new Color(255, 255, 255, 22);
	private static final Color AXIS_TEXT = new Color(175, 180, 190);
	private static final Color PAUSE_FILL = new Color(70, 82, 102, 55);
	private static final Color PAUSE_BORDER = new Color(110, 125, 150, 90);
	private static final Color SELECTION_FILL = new Color(220, 138, 0, 28);
	private static final Color START_COLOR = new Color(76, 195, 106);
	private static final Color END_COLOR = ColorScheme.BRAND_ORANGE;
	private static final Color IN_SEL_DOT = ColorScheme.BRAND_ORANGE;
	private static final Color IN_SEL_STEM = new Color(220, 138, 0, 145);
	private static final Color OUT_SEL_DOT = new Color(130, 140, 155, 175);
	private static final Color OUT_SEL_STEM = new Color(110, 120, 135, 95);
	private static final Color STRIP_BG = new Color(20, 22, 26);

	private static final Stroke DASHED_STROKE = new BasicStroke(
		1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 4f}, 0f);
	private static final Stroke MARKER_STROKE = new BasicStroke(2f);

	private final AutoTrackLog autoTrackLog;
	private final TimelineSelectionModel selectionModel;
	private final Consumer<Mode> modeChangedCallback;

	private final SimpleDateFormat timeSecFmt = new SimpleDateFormat("HH:mm:ss");
	private final SimpleDateFormat timeMinFmt = new SimpleDateFormat("HH:mm");

	private Mode mode = Mode.DEFAULT;
	private boolean livePreview = true;
	private long frozenNowMs;
	private boolean autoFit = true;
	private long viewStartMs;
	private long viewEndMs;

	private enum DragTarget
	{
		NONE,
		START_MARKER,
		END_MARKER,
		PAN
	}

	private DragTarget dragTarget = DragTarget.NONE;
	private int panStartX;
	private long panOrigViewStart;
	private long panOrigViewEnd;
	private Point hoverPoint;
	private BufferedImage chartImage;
	private boolean chartDirty;
	private long[] hoverIntervals;
	private long renderedStart;
	private final JPopupMenu contextMenu = new JPopupMenu();
	private final JMenuItem startItem;
	private final JMenuItem endItem;
	private long menuTime;
	private BufferedImage selectedClicks;
	private BufferedImage unselectedClicks;

	private boolean draggingMarker()
	{
		return dragTarget == DragTarget.START_MARKER || dragTarget == DragTarget.END_MARKER;
	}

	private void finishDrag()
	{
		if (draggingMarker())
		{
			selectedClicks = null;
			unselectedClicks = null;
			selectionModel.setAdjusting(false);
		}
		dragTarget = DragTarget.NONE;
	}

	@Override
	public void removeNotify()
	{
		finishDrag();
		chartImage = null;
		super.removeNotify();
	}

	public TimelineChartPanel(
		AutoTrackLog autoTrackLog,
		TimelineSelectionModel selectionModel,
		Consumer<Mode> modeChangedCallback)
	{
		this.autoTrackLog = autoTrackLog;
		this.selectionModel = selectionModel;
		this.modeChangedCallback = modeChangedCallback;

		setFont(AXIS_FONT);
		setBackground(BG_COLOR);
		setOpaque(true);
		setPreferredSize(new Dimension(720, 280));
		setMinimumSize(new Dimension(320, 160));

		startItem = menuItem("", () -> {
			long now = getEffectiveNowMs();
			selectionModel.setStartMarker(menuTime, getFirstReferenceMs(now), now);
		});
		endItem = menuItem("", () -> {
			long now = getEffectiveNowMs();
			selectionModel.setEndMarker(menuTime, getFirstReferenceMs(now), now);
		});
		contextMenu.add(startItem);
		contextMenu.add(endItem);
		contextMenu.addSeparator();
		contextMenu.add(menuItem("Select Full Session", selectionModel::resetToFull));
		contextMenu.add(menuItem("Zoom to Selection", this::fitSelection));
		contextMenu.add(menuItem("Reset Zoom (Fit All)", this::fitAll));

		MouseHandler handler = new MouseHandler();
		addMouseListener(handler);
		addMouseMotionListener(handler);
		addMouseWheelListener(handler);
	}

	public Mode getMode()
	{
		return mode;
	}

	public void setMode(Mode newMode)
	{
		this.mode = newMode;
		updateHoverCursor(hoverPoint);
		if (modeChangedCallback != null)
		{
			modeChangedCallback.accept(newMode);
		}
		repaint();
	}

	public boolean isLivePreview()
	{
		return livePreview;
	}

	public long getEffectiveNowMs()
	{
		return livePreview ? System.currentTimeMillis() : frozenNowMs;
	}

	public void setLivePreview(boolean live)
	{
		if (this.livePreview == live)
		{
			return;
		}
		if (!live)
		{
			this.frozenNowMs = System.currentTimeMillis();
		}
		this.livePreview = live;
		refreshChart();
	}

	public void fitAll()
	{
		autoFit = true;
		refreshChart();
	}

	public void fitSelection()
	{
		long now = getEffectiveNowMs();
		long first = getDomainStartMs();
		long domainEnd = getDomainEndMs(now);
		long selStart = selectionModel.resolveStartMs(first, now);
		long selEnd = selectionModel.resolveEndMs(first, now);
		long span = Math.max(MIN_VIEW_SPAN_MS, selEnd - selStart);
		long pad = Math.max(1_000L, span / 10);
		autoFit = false;
		viewStartMs = Math.max(first, selStart - pad);
		viewEndMs = Math.min(domainEnd, selEnd + pad);
		if (viewEndMs - viewStartMs < MIN_VIEW_SPAN_MS)
		{
			long center = (selStart + selEnd) / 2;
			viewStartMs = Math.max(first, center - MIN_VIEW_SPAN_MS / 2);
			viewEndMs = Math.min(domainEnd, viewStartMs + MIN_VIEW_SPAN_MS);
		}
		refreshChart();
	}

	public void zoomBy(double factor, double anchorFraction)
	{
		if (draggingMarker())
		{
			return;
		}
		long now = getEffectiveNowMs();
		long domainStart = getDomainStartMs();
		long domainEnd = getDomainEndMs(now);
		ensureViewport(domainStart, domainEnd);

		long currentSpan = Math.max(1L, viewEndMs - viewStartMs);
		long domainSpan = Math.max(MIN_DOMAIN_SPAN_MS, domainEnd - domainStart);
		long newSpan = (long) Math.round(currentSpan * factor);

		if (newSpan >= domainSpan)
		{
			autoFit = true;
			viewStartMs = domainStart;
			viewEndMs = domainEnd;
			refreshChart();
			return;
		}

		newSpan = Math.max(MIN_VIEW_SPAN_MS, newSpan);
		long anchorTime = viewStartMs + (long) Math.round(currentSpan * anchorFraction);
		long nextStart = anchorTime - (long) Math.round(newSpan * anchorFraction);
		long nextEnd = nextStart + newSpan;

		if (nextStart < domainStart)
		{
			nextStart = domainStart;
			nextEnd = nextStart + newSpan;
		}
		if (nextEnd > domainEnd)
		{
			nextEnd = domainEnd;
			nextStart = Math.max(domainStart, nextEnd - newSpan);
		}

		autoFit = false;
		viewStartMs = nextStart;
		viewEndMs = nextEnd;
		refreshChart();
	}

	long getFirstReferenceMs(long now)
	{
		long first = autoTrackLog.getFirstClickTime();
		return livePreview || first <= now ? first : getDomainStartMs();
	}

	private long getDomainStartMs()
	{
		return Math.min(autoTrackLog.getTrackingStartTime(), autoTrackLog.getFirstClickTime());
	}

	private long getDomainEndMs(long effectiveNowMs)
	{
		long start = getDomainStartMs();
		long latest = livePreview
			? Math.max(effectiveNowMs, autoTrackLog.getLastClickTime())
			: effectiveNowMs;
		return Math.max(latest, start + MIN_DOMAIN_SPAN_MS);
	}

	private void ensureViewport(long domainStart, long domainEnd)
	{
		if (draggingMarker())
		{
			return;
		}
		if (autoFit || viewEndMs <= viewStartMs)
		{
			viewStartMs = domainStart;
			viewEndMs = domainEnd;
		}
		else
		{
			long span = Math.max(MIN_VIEW_SPAN_MS, viewEndMs - viewStartMs);
			if (viewStartMs < domainStart)
			{
				viewStartMs = domainStart;
				viewEndMs = Math.min(domainEnd, viewStartMs + span);
			}
			if (viewEndMs > domainEnd)
			{
				viewEndMs = domainEnd;
				viewStartMs = Math.max(domainStart, viewEndMs - span);
			}
		}
	}

	private Rectangle getPlotRect()
	{
		int x = PAD_LEFT;
		int y = PAD_TOP;
		int w = Math.max(1, getWidth() - PAD_LEFT - PAD_RIGHT);
		int h = Math.max(1, getHeight() - PAD_TOP - STRIP_HEIGHT - PAD_BOTTOM);
		return new Rectangle(x, y, w, h);
	}

	private int timeToX(long timeMs, Rectangle plot)
	{
		long span = Math.max(1L, viewEndMs - viewStartMs);
		double frac = (timeMs - viewStartMs) / (double) span;
		return plot.x + (int) Math.round(frac * plot.width);
	}

	private long xToTime(int x, Rectangle plot)
	{
		double frac = (x - plot.x) / (double) Math.max(1, plot.width);
		frac = Math.max(0.0, Math.min(1.0, frac));
		return viewStartMs + Math.round(frac * (viewEndMs - viewStartMs));
	}

	private int intervalToY(long intervalMs, Rectangle plot)
	{
		double clamped = Math.max(MIN_INTERVAL_MS, Math.min(MAX_INTERVAL_MS, (double) intervalMs));
		double norm = (Math.log(clamped) - LOG_MIN) / (LOG_MAX - LOG_MIN);
		return plot.y + plot.height - (int) Math.round(norm * (plot.height - 8)) - 4;
	}

	void refreshChart()
	{
		chartDirty = true;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		Rectangle plot = getPlotRect();
		if (dragTarget != DragTarget.NONE)
		{
			super.paintComponent(g);
			Graphics2D graphics = (Graphics2D) g.create();
			drawChart(graphics, plot);
			graphics.dispose();
			return;
		}

		// Mouse motion changes only the overlay between live updates.
		Graphics2D target = (Graphics2D) g;
		double scaleX = target.getTransform().getScaleX();
		double scaleY = target.getTransform().getScaleY();
		int width = (int) Math.ceil(getWidth() * scaleX);
		int height = (int) Math.ceil(getHeight() * scaleY);
		if (chartImage == null || chartImage.getWidth() != width || chartImage.getHeight() != height)
		{
			chartImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			chartDirty = true;
		}
		if (chartDirty)
		{
			Graphics2D graphics = chartImage.createGraphics();
			graphics.scale(scaleX, scaleY);
			super.paintComponent(graphics);
			drawChart(graphics, plot);
			graphics.dispose();
			chartDirty = false;
		}
		g.drawImage(chartImage, 0, 0, getWidth(), getHeight(), null);
		if (hoverPoint != null && plot.contains(hoverPoint) && !contextMenu.isVisible())
		{
			Graphics2D overlay = (Graphics2D) g.create();
			overlay.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			overlay.setColor(new Color(255, 255, 255, 70));
			overlay.setStroke(DASHED_STROKE);
			overlay.drawLine(hoverPoint.x, plot.y, hoverPoint.x, plot.y + plot.height + STRIP_HEIGHT);
			overlay.setStroke(target.getStroke());
			drawHoverTooltip(overlay, plot, renderedStart);
			overlay.dispose();
		}
	}

	private void drawChart(Graphics2D g2, Rectangle plot)
	{
		g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

		long now = getEffectiveNowMs();
		long domainStart = getDomainStartMs();
		long domainEnd = getDomainEndMs(now);
		ensureViewport(domainStart, domainEnd);

		int stripTop = plot.y + plot.height;
		int stripBottom = stripTop + STRIP_HEIGHT;

		// Plot background and click strip background
		g2.setColor(PLOT_BG);
		g2.fillRect(plot.x, plot.y, plot.width, plot.height);
		g2.setColor(STRIP_BG);
		g2.fillRect(plot.x, stripTop, plot.width, STRIP_HEIGHT);

		long firstRef = getFirstReferenceMs(now);
		long selStart = selectionModel.resolveStartMs(firstRef, now);
		long selEnd = selectionModel.resolveEndMs(firstRef, now);

		// Clip to plot + strip for horizontal elements
		Graphics2D plotG = (Graphics2D) g2.create();
		plotG.clipRect(plot.x, plot.y, plot.width, plot.height + STRIP_HEIGHT);

		// Logged-out pause spans
		drawPauseSpans(plotG, plot, autoTrackLog.getPauseSpans(now), now);

		// Selection shaded region
		int selStartX = timeToX(selStart, plot);
		int selEndX = timeToX(selEnd, plot);
		int bandLeft = Math.max(plot.x, Math.min(selStartX, selEndX));
		int bandRight = Math.min(plot.x + plot.width, Math.max(selStartX, selEndX));
		if (bandRight > bandLeft)
		{
			plotG.setColor(SELECTION_FILL);
			plotG.fillRect(bandLeft, plot.y, bandRight - bandLeft, plot.height + STRIP_HEIGHT);
		}

		// Horizontal Y gridlines
		drawYGridLines(g2, plotG, plot);

		// Vertical X gridlines & labels
		drawXAxis(g2, plotG, plot, stripBottom);

		// Click intervals & click strip
		if (draggingMarker())
		{
			// Only the selection boundaries move during a drag.
			if (selectedClicks == null || selectedClicks.getWidth() != plot.width
				|| selectedClicks.getHeight() != plot.height + STRIP_HEIGHT)
			{
				List<ClickRecord> clicks = visibleClicks(now);
				selectedClicks = renderClicks(plot, clicks, true);
				unselectedClicks = renderClicks(plot, clicks, false);
			}
			drawClickSlice(plotG, plot, unselectedClicks, plot.x, bandLeft);
			drawClickSlice(plotG, plot, selectedClicks, bandLeft, bandRight + 1);
			drawClickSlice(plotG, plot, unselectedClicks, bandRight + 1, plot.x + plot.width);
		}
		else
		{
			renderedStart = selStart;
			hoverIntervals = drawClicks(plotG, plot, stripTop, visibleClicks(now), selStart, selEnd);
		}

		// Empty state hint
		if (autoTrackLog.isEmpty() || (!livePreview && autoTrackLog.getFirstClickTime() > now))
		{
			drawEmptyHint(plotG, plot);
		}

		plotG.dispose();

		// Plot frame outline
		g2.setColor(new Color(255, 255, 255, 35));
		g2.drawRect(plot.x, plot.y, plot.width, plot.height + STRIP_HEIGHT);

		// Start and End marker lines + handles (drawn unclipped above plot)
		drawMarkers(g2, plot, stripBottom, selStartX, selEndX);
	}

	private void drawPauseSpans(Graphics2D g2, Rectangle plot, List<long[]> spans, long effectiveNowMs)
	{
		g2.setFont(PAUSE_FONT);
		for (long[] span : spans)
		{
			long spanEnd = Math.min(span[1], effectiveNowMs);
			if (spanEnd < viewStartMs || span[0] > viewEndMs || spanEnd <= span[0])
			{
				continue;
			}
			int x1 = Math.max(plot.x, timeToX(span[0], plot));
			int x2 = Math.min(plot.x + plot.width, timeToX(spanEnd, plot));
			if (x2 <= x1)
			{
				continue;
			}
			g2.setColor(PAUSE_FILL);
			g2.fillRect(x1, plot.y, x2 - x1, plot.height);
			g2.setColor(PAUSE_BORDER);
			g2.drawLine(x1, plot.y, x1, plot.y + plot.height);
			g2.drawLine(x2, plot.y, x2, plot.y + plot.height);
			if (x2 - x1 >= 70)
			{
				String lbl = "Logged out";
				FontMetrics fm = g2.getFontMetrics();
				int lx = x1 + (x2 - x1 - fm.stringWidth(lbl)) / 2;
				int ly = plot.y + 16;
				g2.setColor(new Color(185, 195, 212, 190));
				g2.drawString(lbl, lx, ly);
			}
		}
	}

	private void drawYGridLines(Graphics2D outerG, Graphics2D plotG, Rectangle plot)
	{
		outerG.setFont(AXIS_FONT);
		FontMetrics fm = outerG.getFontMetrics();

		Stroke prev = plotG.getStroke();
		plotG.setStroke(DASHED_STROKE);
		for (int i = 0; i < Y_GRID_MS.length; i++)
		{
			int y = intervalToY(Y_GRID_MS[i], plot);
			plotG.setColor(GRID_COLOR);
			plotG.drawLine(plot.x, y, plot.x + plot.width, y);

			outerG.setColor(AXIS_TEXT);
			String label = Y_GRID_LABELS[i];
			outerG.drawString(label, plot.x - fm.stringWidth(label) - 7, y + fm.getAscent() / 2 - 1);
		}
		plotG.setStroke(prev);
	}

	private void drawXAxis(Graphics2D outerG, Graphics2D plotG, Rectangle plot, int stripBottom)
	{
		long span = Math.max(1L, viewEndMs - viewStartMs);
		long step = chooseTimeTickStep(span, Math.max(2, plot.width / 90));
		SimpleDateFormat fmt = span < 10 * 60_000L ? timeSecFmt : timeMinFmt;

		outerG.setFont(AXIS_FONT);
		FontMetrics fm = outerG.getFontMetrics();

		long firstTick = ((viewStartMs + step - 1) / step) * step;
		for (long t = firstTick; t <= viewEndMs; t += step)
		{
			int x = timeToX(t, plot);
			plotG.setColor(GRID_COLOR);
			plotG.drawLine(x, plot.y, x, plot.y + plot.height);

			outerG.setColor(AXIS_TEXT);
			outerG.drawLine(x, stripBottom, x, stripBottom + 4);
			String label = fmt.format(new Date(t));
			int lw = fm.stringWidth(label);
			int lx = Math.max(plot.x, Math.min(plot.x + plot.width - lw, x - lw / 2));
			outerG.drawString(label, lx, stripBottom + 17);
		}
	}

	private static long chooseTimeTickStep(long spanMs, int maxTicks)
	{
		long[] candidates = {
			1_000L, 2_000L, 5_000L, 10_000L, 15_000L, 30_000L,
			60_000L, 2 * 60_000L, 5 * 60_000L, 10 * 60_000L, 15 * 60_000L, 30 * 60_000L,
			60 * 60_000L, 2 * 60 * 60_000L, 4 * 60 * 60_000L
		};
		for (long c : candidates)
		{
			if (spanMs / c <= maxTicks)
			{
				return c;
			}
		}
		return 6 * 60 * 60_000L;
	}

	private List<ClickRecord> visibleClicks(long now)
	{
		return autoTrackLog.getChartClicks(viewStartMs, livePreview ? viewEndMs : Math.min(viewEndMs, now));
	}

	private BufferedImage renderClicks(Rectangle plot, List<ClickRecord> clicks, boolean selected)
	{
		BufferedImage image = new BufferedImage(plot.width, plot.height + STRIP_HEIGHT, BufferedImage.TYPE_INT_ARGB_PRE);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.translate(-plot.x, -plot.y);
		drawClicks(g, plot, plot.y + plot.height, clicks, selected ? Long.MIN_VALUE : Long.MAX_VALUE, Long.MAX_VALUE);
		g.dispose();
		return image;
	}

	private static void drawClickSlice(Graphics2D g, Rectangle plot, BufferedImage image, int left, int right)
	{
		if (right > left)
		{
			g.drawImage(image, left, plot.y, right, plot.y + image.getHeight(),
				left - plot.x, 0, right - plot.x, image.getHeight(), null);
		}
	}

	private long[] drawClicks(
		Graphics2D g2,
		Rectangle plot,
		int stripTop,
		List<ClickRecord> clicks,
		long selStart,
		long selEnd)
	{
		int baselineY = plot.y + plot.height;
		int colCount = Math.max(1, plot.width);
		int[] minY = new int[colCount];
		int[] maxY = new int[colCount];
		// Keep only the first interval per pixel. The first click has no predecessor (-1).
		long[] intervals = new long[colCount + 1];
		Arrays.fill(intervals, Long.MIN_VALUE);
		boolean[] colSelected = new boolean[colCount];
		boolean[] colCapped = new boolean[colCount];
		Arrays.fill(minY, Integer.MAX_VALUE);
		Arrays.fill(maxY, Integer.MIN_VALUE);

		for (int i = 0; i < clicks.size(); i++)
		{
			long t = clicks.get(i).getTimestamp();
			if (t < viewStartMs || t > viewEndMs)
			{
				continue;
			}

			int x = timeToX(t, plot);
			int col = x - plot.x;
			if (col < 0 || col > colCount)
			{
				continue;
			}

			boolean inSel = t >= selStart && t <= selEnd;

			if (intervals[col] == Long.MIN_VALUE)
			{
				intervals[col] = i == 0 ? -1L : t - clicks.get(i - 1).getTimestamp();
			}
			if (col == colCount)
			{
				continue;
			}
			colSelected[col] |= inSel;

			if (i > 0)
			{
				long interval = Math.max(0L, t - clicks.get(i - 1).getTimestamp());
				int y = intervalToY(interval, plot);
				if (y < minY[col])
				{
					minY[col] = y;
				}
				if (y > maxY[col])
				{
					maxY[col] = y;
				}
				if (interval > MAX_INTERVAL_MS)
				{
					colCapped[col] = true;
				}
			}
		}

		for (int col = 0; col < colCount; col++)
		{
			if (intervals[col] == Long.MIN_VALUE)
			{
				continue;
			}
			int x = plot.x + col;
			boolean inSel = colSelected[col];

			g2.setColor(inSel ? IN_SEL_DOT : OUT_SEL_DOT);
			g2.drawLine(x, stripTop + 2, x, stripTop + STRIP_HEIGHT - 2);
			if (minY[col] == Integer.MAX_VALUE)
			{
				continue;
			}

			g2.setColor(inSel ? IN_SEL_STEM : OUT_SEL_STEM);
			g2.drawLine(x, baselineY, x, minY[col]);

			if (maxY[col] > minY[col] + 1)
			{
				g2.setColor(inSel ? IN_SEL_DOT : OUT_SEL_DOT);
				g2.drawLine(x, minY[col], x, maxY[col]);
			}

			g2.setColor(inSel ? IN_SEL_DOT : OUT_SEL_DOT);
			g2.fillOval(x - 2, minY[col] - 2, 5, 5);

			if (colCapped[col])
			{
				g2.setColor(Color.WHITE);
				g2.fillRect(x - 1, minY[col] - 4, 3, 2);
			}
		}
		return intervals;
	}

	private void drawEmptyHint(Graphics2D g2, Rectangle plot)
	{
		String msg = "Clicks while logged in will appear here automatically";
		g2.setFont(HINT_FONT);
		FontMetrics fm = g2.getFontMetrics();
		int x = plot.x + (plot.width - fm.stringWidth(msg)) / 2;
		int y = plot.y + plot.height / 2;
		g2.setColor(new Color(175, 180, 190));
		g2.drawString(msg, x, y);
	}

	private void drawMarkers(
		Graphics2D g2,
		Rectangle plot,
		int stripBottom,
		int startX,
		int endX)
	{
		g2.setFont(PILL_FONT);
		FontMetrics fm = g2.getFontMetrics();

		String startText = "START";
		String endText = (selectionModel.isPinEndToNow() && livePreview) ? "END • LIVE" : "END";

		int startPillW = fm.stringWidth(startText) + 14;
		int endPillW = fm.stringWidth(endText) + 14;

		int startPillX = startX - startPillW / 2;
		int endPillX = endX - endPillW / 2;

		if (startPillX + startPillW + 4 > endPillX)
		{
			int mid = (startX + endX) / 2;
			startPillX = mid - startPillW - 2;
			endPillX = mid + 2;
		}
		startPillX = Math.max(plot.x - 10, Math.min(plot.x + plot.width - startPillW + 10, startPillX));
		endPillX = Math.max(plot.x - 10, Math.min(plot.x + plot.width - endPillW + 10, endPillX));

		if (startX >= plot.x - 2 && startX <= plot.x + plot.width + 2)
		{
			drawSingleMarker(g2, plot, stripBottom, startX, startPillX, startPillW, startText, START_COLOR);
		}
		if (endX >= plot.x - 2 && endX <= plot.x + plot.width + 2)
		{
			drawSingleMarker(g2, plot, stripBottom, endX, endPillX, endPillW, endText, END_COLOR);
		}
	}

	private void drawSingleMarker(
		Graphics2D g2,
		Rectangle plot,
		int stripBottom,
		int lineX,
		int pillX,
		int pillW,
		String label,
		Color color)
	{
		Stroke prev = g2.getStroke();
		g2.setColor(color);
		g2.setStroke(MARKER_STROKE);
		g2.drawLine(lineX, plot.y, lineX, stripBottom);
		g2.setStroke(prev);

		int pillH = 20;
		int pillY = plot.y - pillH - 5;
		g2.setColor(color);
		g2.fillRoundRect(pillX, pillY, pillW, pillH, 6, 6);

		int[] tx = {lineX - 4, lineX + 4, lineX};
		int[] ty = {pillY + pillH, pillY + pillH, plot.y};
		g2.fillPolygon(tx, ty, 3);

		FontMetrics fm = g2.getFontMetrics();
		g2.setColor(new Color(18, 20, 24));
		int textY = pillY + (pillH - fm.getHeight()) / 2 + fm.getAscent();
		g2.drawString(label, pillX + (pillW - fm.stringWidth(label)) / 2, textY);
	}

	private void drawHoverTooltip(Graphics2D g2, Rectangle plot, long selStart)
	{
		long hoverTime = xToTime(hoverPoint.x, plot);
		String timeStr = timeSecFmt.format(new Date(hoverTime));

		Long nearestInterval = null;
		int bestDist = 14;
		int center = hoverPoint.x - plot.x;
		for (int col = Math.max(0, center - 13); col <= Math.min(plot.width, center + 13); col++)
		{
			long interval = hoverIntervals[col];
			int distance = Math.abs(col - center);
			if (interval != Long.MIN_VALUE && distance < bestDist)
			{
				bestDist = distance;
				nearestInterval = interval < 0 ? null : interval;
			}
		}

		String line1 = timeStr;
		String line2 = nearestInterval != null
			? "Interval: " + formatIntervalShort(nearestInterval)
			: (hoverTime >= selStart ? "+" + DurationFormatter.format(hoverTime - selStart) + " from Start" : "Before Start");

		g2.setFont(TOOLTIP_FONT);
		FontMetrics fm = g2.getFontMetrics();
		int boxW = Math.max(fm.stringWidth(line1), fm.stringWidth(line2)) + 18;
		int boxH = 42;
		int bx = hoverPoint.x + 12;
		if (bx + boxW > plot.x + plot.width - 4)
		{
			bx = hoverPoint.x - boxW - 12;
		}
		int by = Math.max(plot.y + 6, Math.min(plot.y + plot.height - boxH - 6, hoverPoint.y - boxH / 2));

		g2.setColor(new Color(18, 20, 24, 235));
		g2.fillRoundRect(bx, by, boxW, boxH, 6, 6);
		g2.setColor(new Color(255, 255, 255, 45));
		g2.drawRoundRect(bx, by, boxW, boxH, 6, 6);

		g2.setColor(Color.WHITE);
		g2.drawString(line1, bx + 9, by + 17);
		g2.setColor(ColorScheme.LIGHT_GRAY_COLOR);
		g2.drawString(line2, bx + 9, by + 33);
	}

	private static String formatIntervalShort(long ms)
	{
		if (ms >= 60_000L)
		{
			return DurationFormatter.format(ms);
		}
		if (ms >= 1_000L)
		{
			return String.format("%.1fs", ms / 1000.0);
		}
		return ms + "ms";
	}

	private DragTarget hitTestMarker(Point p, Rectangle plot)
	{
		if (p == null || p.y < 4 || p.y > plot.y + plot.height + STRIP_HEIGHT)
		{
			return DragTarget.NONE;
		}
		long now = getEffectiveNowMs();
		long firstRef = getFirstReferenceMs(now);
		int startX = timeToX(selectionModel.resolveStartMs(firstRef, now), plot);
		int endX = timeToX(selectionModel.resolveEndMs(firstRef, now), plot);

		int distStart = Math.abs(p.x - startX);
		int distEnd = Math.abs(p.x - endX);
		if (distStart <= HIT_RADIUS && distEnd <= HIT_RADIUS)
		{
			return distStart <= distEnd ? DragTarget.START_MARKER : DragTarget.END_MARKER;
		}
		if (distStart <= HIT_RADIUS)
		{
			return DragTarget.START_MARKER;
		}
		if (distEnd <= HIT_RADIUS)
		{
			return DragTarget.END_MARKER;
		}
		return DragTarget.NONE;
	}

	private void updateHoverCursor(Point p)
	{
		if (mode == Mode.PLACE_START || mode == Mode.PLACE_END)
		{
			setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
			return;
		}
		Rectangle plot = getPlotRect();
		DragTarget hit = hitTestMarker(p, plot);
		if (hit == DragTarget.START_MARKER || hit == DragTarget.END_MARKER)
		{
			setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
		}
		else if (!autoFit && p != null && plot.contains(p))
		{
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		}
		else
		{
			setCursor(Cursor.getDefaultCursor());
		}
	}

	private static JMenuItem menuItem(String text, Runnable action)
	{
		JMenuItem item = new JMenuItem(text);
		item.setFont(MENU_FONT);
		item.addActionListener(e -> action.run());
		return item;
	}

	private void showContextMenu(MouseEvent e, Rectangle plot)
	{
		menuTime = xToTime(e.getX(), plot);
		String timeLabel = timeSecFmt.format(new Date(menuTime));
		startItem.setText("Set Start Marker (" + timeLabel + ")");
		endItem.setText("Set End Marker (" + timeLabel + ")");
		hoverPoint = null;
		repaint();
		contextMenu.show(this, e.getX(), e.getY());
	}

	private class MouseHandler extends MouseAdapter
	{
		@Override
		public void mousePressed(MouseEvent e)
		{
			if (draggingMarker())
			{
				return;
			}
			Rectangle plot = getPlotRect();
			if (SwingUtilities.isRightMouseButton(e))
			{
				showContextMenu(e, plot);
				return;
			}

			long now = getEffectiveNowMs();
			long domainStart = getDomainStartMs();
			long domainEnd = getDomainEndMs(now);
			ensureViewport(domainStart, domainEnd);
			long firstRef = getFirstReferenceMs(now);

			if (SwingUtilities.isMiddleMouseButton(e))
			{
				startPan(e);
				return;
			}

			if (!SwingUtilities.isLeftMouseButton(e))
			{
				return;
			}

			if (mode == Mode.PLACE_START || e.isShiftDown())
			{
				selectionModel.setStartMarker(xToTime(e.getX(), plot), firstRef, now);
				if (mode == Mode.PLACE_START)
				{
					setMode(Mode.DEFAULT);
				}
				return;
			}
			if (mode == Mode.PLACE_END || e.isControlDown() || e.isAltDown())
			{
				selectionModel.setEndMarker(xToTime(e.getX(), plot), firstRef, now);
				if (mode == Mode.PLACE_END)
				{
					setMode(Mode.DEFAULT);
				}
				return;
			}

			DragTarget hit = hitTestMarker(e.getPoint(), plot);
			if (hit == DragTarget.START_MARKER || hit == DragTarget.END_MARKER)
			{
				selectionModel.setAdjusting(true);
				dragTarget = hit;
				return;
			}

			if (!autoFit && plot.contains(e.getPoint()))
			{
				startPan(e);
			}
		}

		private void startPan(MouseEvent e)
		{
			dragTarget = DragTarget.PAN;
			panStartX = e.getX();
			panOrigViewStart = viewStartMs;
			panOrigViewEnd = viewEndMs;
			setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
		}

		@Override
		public void mouseDragged(MouseEvent e)
		{
			hoverPoint = e.getPoint();
			Rectangle plot = getPlotRect();
			long now = getEffectiveNowMs();
			long domainStart = getDomainStartMs();
			long domainEnd = getDomainEndMs(now);
			long firstRef = getFirstReferenceMs(now);

			if (dragTarget == DragTarget.START_MARKER)
			{
				long t = xToTime(e.getX(), plot);
				long currentEnd = selectionModel.resolveEndMs(firstRef, now);
				selectionModel.setStartMarker(t, firstRef, now);
				if (t > currentEnd)
				{
					dragTarget = DragTarget.END_MARKER;
				}
				repaint();
			}
			else if (dragTarget == DragTarget.END_MARKER)
			{
				long t = xToTime(e.getX(), plot);
				long currentStart = selectionModel.resolveStartMs(firstRef, now);
				selectionModel.setEndMarker(t, firstRef, now);
				if (t < currentStart)
				{
					dragTarget = DragTarget.START_MARKER;
				}
				repaint();
			}
			else if (dragTarget == DragTarget.PAN)
			{
				long span = panOrigViewEnd - panOrigViewStart;
				int dx = e.getX() - panStartX;
				long deltaMs = Math.round(-(dx / (double) Math.max(1, plot.width)) * span);
				long nextStart = panOrigViewStart + deltaMs;
				long nextEnd = panOrigViewEnd + deltaMs;
				if (nextStart < domainStart)
				{
					nextStart = domainStart;
					nextEnd = nextStart + span;
				}
				if (nextEnd > domainEnd)
				{
					nextEnd = domainEnd;
					nextStart = Math.max(domainStart, nextEnd - span);
				}
				viewStartMs = nextStart;
				viewEndMs = nextEnd;
				repaint();
			}
		}

		@Override
		public void mouseReleased(MouseEvent e)
		{
			if (draggingMarker() && !SwingUtilities.isLeftMouseButton(e))
			{
				return;
			}
			if (dragTarget != DragTarget.NONE)
			{
				finishDrag();
				refreshChart();
			}
			updateHoverCursor(e.getPoint());
		}

		@Override
		public void mouseMoved(MouseEvent e)
		{
			hoverPoint = e.getPoint();
			updateHoverCursor(hoverPoint);
			repaint();
		}

		@Override
		public void mouseExited(MouseEvent e)
		{
			hoverPoint = null;
			if (dragTarget == DragTarget.NONE)
			{
				setCursor(Cursor.getDefaultCursor());
			}
			repaint();
		}

		@Override
		public void mouseWheelMoved(MouseWheelEvent e)
		{
			Rectangle plot = getPlotRect();
			double anchor = (e.getX() - plot.x) / (double) Math.max(1, plot.width);
			anchor = Math.max(0.0, Math.min(1.0, anchor));
			double factor = e.getWheelRotation() < 0 ? 0.78 : 1.28;
			zoomBy(factor, anchor);
		}
	}
}
