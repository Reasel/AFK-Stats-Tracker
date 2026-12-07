package com.afkstatstracker;

import static java.awt.Cursor.DEFAULT_CURSOR;
import static java.awt.Cursor.E_RESIZE_CURSOR;
import static java.awt.Cursor.MOVE_CURSOR;
import static java.awt.Cursor.NE_RESIZE_CURSOR;
import static java.awt.Cursor.NW_RESIZE_CURSOR;
import static java.awt.Cursor.N_RESIZE_CURSOR;
import static java.awt.Cursor.SE_RESIZE_CURSOR;
import static java.awt.Cursor.SW_RESIZE_CURSOR;
import static java.awt.Cursor.S_RESIZE_CURSOR;
import static java.awt.Cursor.W_RESIZE_CURSOR;
import static java.awt.Cursor.getDefaultCursor;
import static java.awt.Cursor.getPredefinedCursor;
import static java.awt.RenderingHints.KEY_ANTIALIASING;
import static java.awt.RenderingHints.VALUE_ANTIALIAS_ON;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static java.lang.Math.round;
import static javax.swing.SwingUtilities.getWindowAncestor;
import static javax.swing.SwingUtilities.invokeLater;
import static javax.swing.SwingUtilities.isLeftMouseButton;

import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Rectangle2D;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLayer;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.KeyStroke;
import javax.swing.MenuSelectionManager;
import javax.swing.plaf.LayerUI;
import javax.swing.text.JTextComponent;
import net.runelite.api.Client;

/**
 * In-game popup over the RuneLite canvas: a utility JWindow owned by the client window
 * (modeled on Reimagined World Map's BigWindow). Stays crisp with Stretched Mode, moves
 * and resizes with the game canvas, and avoids stealing keyboard focus except when typing
 * into a text field. Swing thread only.
 */
public class TimelinePopupWindow
{
	static final Color FRAME = new Color(30, 32, 37);
	static final Color FRAME_BORDER = new Color(255, 255, 255, 40);
	static final Color GRIP_DOTS = new Color(255, 255, 255, 90);
	static final int EDGE = 8;
	static final int BOTTOM = 12;
	static final int MIN_WIDTH = 600;
	static final int MIN_HEIGHT = 340;
	private static final int[] CURSORS = {
		DEFAULT_CURSOR, W_RESIZE_CURSOR, E_RESIZE_CURSOR,
		DEFAULT_CURSOR, N_RESIZE_CURSOR, NW_RESIZE_CURSOR, NE_RESIZE_CURSOR,
		DEFAULT_CURSOR, S_RESIZE_CURSOR, SW_RESIZE_CURSOR, SE_RESIZE_CURSOR
	};

	private final Client client;
	private final JComponent content;
	private final Consumer<String> saveBounds;
	private final Predicate<KeyEvent> isToggleKey;
	private final Runnable onOpened;
	private final Runnable onClosed;

	private JWindow window;
	private Canvas watchedCanvas;
	private Window watchedFrame;
	private Rectangle2D relative;
	private boolean maximised;
	private boolean fromOutside;

	private final ComponentListener follower = new ComponentAdapter()
	{
		@Override
		public void componentMoved(ComponentEvent e)
		{
			if (isOpen())
			{
				place();
			}
		}

		@Override
		public void componentResized(ComponentEvent e)
		{
			if (isOpen())
			{
				place();
			}
		}

		@Override
		public void componentHidden(ComponentEvent e)
		{
			close();
		}
	};

	private final WindowAdapter gameFocus = new WindowAdapter()
	{
		@Override
		public void windowActivated(WindowEvent e)
		{
			invokeLater(TimelinePopupWindow.this::followGame);
		}

		@Override
		public void windowDeactivated(WindowEvent e)
		{
			invokeLater(TimelinePopupWindow.this::followGame);
		}
	};

	public TimelinePopupWindow(
		Client client,
		JComponent content,
		String savedBounds,
		Consumer<String> saveBounds,
		Predicate<KeyEvent> isToggleKey,
		Runnable onOpened,
		Runnable onClosed)
	{
		this.client = client;
		this.content = content;
		this.saveBounds = saveBounds;
		this.isToggleKey = isToggleKey;
		this.onOpened = onOpened;
		this.onClosed = onClosed;

		Object[] decoded = decode(savedBounds);
		if (decoded != null)
		{
			relative = (Rectangle2D) decoded[0];
			maximised = (Boolean) decoded[1];
		}
	}

	public boolean isOpen()
	{
		return window != null && window.isVisible();
	}

	public boolean isMaximised()
	{
		return maximised;
	}

	public void toggle()
	{
		if (isOpen())
		{
			close();
		}
		else
		{
			open();
		}
	}

	public void open()
	{
		Canvas canvas = client.getCanvas();
		if (canvas == null || !canvas.isShowing())
		{
			return;
		}
		if (window == null)
		{
			window = new JWindow(getWindowAncestor(canvas));
			window.setType(Window.Type.UTILITY);
			window.setAutoRequestFocus(false);
			window.setFocusableWindowState(false);
			window.addWindowFocusListener(new WindowAdapter()
			{
				@Override
				public void windowLostFocus(WindowEvent e)
				{
					window.setFocusableWindowState(false);
				}
			});
			window.setContentPane(new JLayer<>(buildFrame(), new FirstClick()));
		}
		watch(canvas);
		place();
		if (!window.isVisible())
		{
			window.setVisible(true);
			invokeLater(this::place);
			if (onOpened != null)
			{
				onOpened.run();
			}
		}
	}

	public void close()
	{
		if (window != null && window.isVisible())
		{
			window.setFocusableWindowState(false);
			window.setVisible(false);
			if (onClosed != null)
			{
				onClosed.run();
			}
		}
	}

	public void toggleMaximised()
	{
		maximised = !maximised;
		save();
		place();
	}

	/**
	 * Allows a text field inside the unfocusable utility window to take keyboard focus when clicked.
	 */
	public static void typable(JTextComponent field)
	{
		field.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				Window host = getWindowAncestor(field);
				if (host != null && !host.getFocusableWindowState())
				{
					host.setFocusableWindowState(true);
					invokeLater(field::requestFocus);
				}
			}
		});
	}

	static boolean menuOpen()
	{
		return MenuSelectionManager.defaultManager().getSelectedPath().length > 0;
	}

	private static Rectangle onScreen(Component c)
	{
		return new Rectangle(c.getLocationOnScreen(), c.getSize());
	}

	private void setHostBounds(Rectangle screenBounds)
	{
		if (!window.getBounds().equals(screenBounds))
		{
			window.setBounds(screenBounds);
			window.validate();
		}
	}

	private boolean closeKey(KeyEvent e)
	{
		Object owner = e.getSource();
		if (!isOpen() || menuOpen() || (owner instanceof JTextComponent
			&& (e.getKeyCode() != KeyEvent.VK_ESCAPE || !((JTextComponent) owner).getText().isEmpty())))
		{
			return false;
		}
		if (e.getKeyCode() == KeyEvent.VK_ESCAPE || (isToggleKey != null && isToggleKey.test(e)))
		{
			close();
			return true;
		}
		return false;
	}

	private void followGame()
	{
		Window frame = watchedFrame;
		if (window != null && frame != null && !window.isFocused())
		{
			fromOutside = !frame.isActive();
			window.setFocusableWindowState(fromOutside);
		}
	}

	private void giveKeysBack()
	{
		Canvas canvas = watchedCanvas;
		if (isOpen() && window.isFocused() && !menuOpen() && canvas != null && canvas.isShowing())
		{
			window.setFocusableWindowState(false);
		}
	}

	private JPanel buildFrame()
	{
		JPanel root = new JPanel(new BorderLayout())
		{
			@Override
			protected boolean processKeyBinding(KeyStroke ks, KeyEvent e, int condition, boolean pressed)
			{
				return (pressed && closeKey(e)) || super.processKeyBinding(ks, e, condition, pressed);
			}

			@Override
			protected void paintComponent(Graphics g)
			{
				super.paintComponent(g);
				paintCornerGrip(g, getWidth(), getHeight());
			}
		};
		root.setBackground(FRAME);
		root.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(FRAME_BORDER),
			BorderFactory.createEmptyBorder(0, EDGE - 1, BOTTOM - 1, EDGE - 1)));
		root.add(new Grip(), BorderLayout.NORTH);
		root.add(content, BorderLayout.CENTER);

		Resizer resizer = new Resizer(root);
		root.addMouseListener(resizer);
		root.addMouseMotionListener(resizer);
		return root;
	}

	private void place()
	{
		Canvas canvas = watchedCanvas;
		if (window == null || canvas == null)
		{
			return;
		}
		if (!canvas.isShowing())
		{
			close();
			return;
		}
		Rectangle view = onScreen(canvas);
		setHostBounds(maximised ? view : fit(relative, view));
	}

	/**
	 * Compute screen bounds from relative fractions of the game canvas, clamped inside the view.
	 */
	static Rectangle fit(Rectangle2D relative, Rectangle view)
	{
		Rectangle2D r = relative != null ? relative : new Rectangle2D.Double(0.08, 0.10, 0.84, 0.78);
		int width = (int) round(r.getWidth() * view.width);
		int height = (int) round(r.getHeight() * view.height);
		width = min(view.width, max(min(MIN_WIDTH, view.width), width));
		height = min(view.height, max(min(MIN_HEIGHT, view.height), height));
		int x = view.x + (int) round(r.getX() * view.width);
		int y = view.y + (int) round(r.getY() * view.height);
		x = max(view.x, min(view.x + view.width - width, x));
		y = max(view.y, min(view.y + view.height - height, y));
		return new Rectangle(x, y, width, height);
	}

	private void setFromScreen(Rectangle bounds)
	{
		Canvas canvas = watchedCanvas;
		if (canvas == null || !canvas.isShowing() || canvas.getWidth() <= 0 || canvas.getHeight() <= 0)
		{
			return;
		}
		Rectangle view = onScreen(canvas);
		Rectangle fitted = fit(fraction(bounds, view), view);
		relative = fraction(fitted, view);
		maximised = false;
		setHostBounds(fitted);
	}

	static Rectangle2D fraction(Rectangle r, Rectangle view)
	{
		return new Rectangle2D.Double(
			(r.x - view.x) / (double) view.width,
			(r.y - view.y) / (double) view.height,
			r.width / (double) view.width,
			r.height / (double) view.height);
	}

	private void save()
	{
		if (saveBounds != null)
		{
			saveBounds.accept(encode(relative, maximised));
		}
	}

	public void restore(String savedBounds)
	{
		Object[] decoded = decode(savedBounds);
		relative = decoded == null ? null : (Rectangle2D) decoded[0];
		maximised = decoded != null && (Boolean) decoded[1];
		place();
	}

	static String encode(Rectangle2D relative, boolean maximised)
	{
		if (relative == null)
		{
			return maximised ? "max" : "";
		}
		return String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f%s",
			relative.getX(), relative.getY(), relative.getWidth(), relative.getHeight(),
			maximised ? ",max" : "");
	}

	static Object[] decode(String saved)
	{
		if (saved == null || saved.trim().isEmpty())
		{
			return null;
		}
		String[] parts = saved.trim().split(",");
		if (parts.length == 1 && "max".equals(parts[0]))
		{
			return new Object[]{null, true};
		}
		if (parts.length != 4 && parts.length != 5)
		{
			return null;
		}
		try
		{
			double x = Double.parseDouble(parts[0]);
			double y = Double.parseDouble(parts[1]);
			double w = Double.parseDouble(parts[2]);
			double h = Double.parseDouble(parts[3]);
			if (!(w > 0.05 && w <= 1.0 && h > 0.05 && h <= 1.0 && x >= -1.0 && x <= 1.0 && y >= -1.0 && y <= 1.0))
			{
				return null;
			}
			return new Object[]{new Rectangle2D.Double(x, y, w, h), parts.length == 5 && "max".equals(parts[4])};
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	private void watch(Canvas canvas)
	{
		if (canvas == watchedCanvas)
		{
			return;
		}
		unwatch();
		watchedCanvas = canvas;
		canvas.addComponentListener(follower);
		watchedFrame = getWindowAncestor(canvas);
		if (watchedFrame != null)
		{
			watchedFrame.addComponentListener(follower);
			watchedFrame.addWindowListener(gameFocus);
		}
	}

	private void unwatch()
	{
		if (watchedCanvas != null)
		{
			watchedCanvas.removeComponentListener(follower);
		}
		if (watchedFrame != null)
		{
			watchedFrame.removeComponentListener(follower);
			watchedFrame.removeWindowListener(gameFocus);
		}
		watchedCanvas = null;
		watchedFrame = null;
	}

	public void dispose()
	{
		close();
		unwatch();
		if (window != null)
		{
			window.dispose();
			window = null;
		}
	}

	private static void paintTopGrip(Graphics g, int width, int height)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setRenderingHint(KEY_ANTIALIASING, VALUE_ANTIALIAS_ON);
		g2.setColor(GRIP_DOTS);
		int cx = width / 2;
		int cy = height / 2;
		for (int i = -2; i <= 2; i++)
		{
			g2.fillOval(cx + i * 6 - 1, cy - 1, 2, 2);
		}
		g2.dispose();
	}

	private static void paintCornerGrip(Graphics g, int width, int height)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setRenderingHint(KEY_ANTIALIASING, VALUE_ANTIALIAS_ON);
		g2.setColor(GRIP_DOTS);
		int[][] offsets = {{4, 4}, {8, 4}, {4, 8}, {12, 4}, {8, 8}, {4, 12}};
		for (int[] off : offsets)
		{
			g2.fillOval(width - off[0] - 1, height - off[1] - 1, 2, 2);
		}
		g2.dispose();
	}

	private class FirstClick extends LayerUI<JComponent>
	{
		@Override
		public void installUI(JComponent c)
		{
			super.installUI(c);
			((JLayer<?>) c).setLayerEventMask(AWTEvent.MOUSE_EVENT_MASK);
		}

		@Override
		protected void processMouseEvent(MouseEvent e, JLayer<? extends JComponent> layer)
		{
			if (e.getID() == MouseEvent.MOUSE_RELEASED && !(e.getComponent() instanceof JTextComponent))
			{
				if (fromOutside)
				{
					fromOutside = false;
					invokeLater(TimelinePopupWindow.this::giveKeysBack);
				}
				else if (window != null && window.isFocused())
				{
					invokeLater(TimelinePopupWindow.this::giveKeysBack);
				}
			}
		}
	}

	private abstract class Drag extends MouseAdapter
	{
		Point grab;
		Rectangle start;

		void grab(MouseEvent e)
		{
			grab = e.getLocationOnScreen();
			start = window.getBounds();
		}

		@Override
		public void mouseReleased(MouseEvent e)
		{
			if (grab != null)
			{
				grab = null;
				save();
			}
		}
	}

	private class Grip extends JComponent
	{
		Grip()
		{
			setPreferredSize(new Dimension(100, 10));
			setCursor(getPredefinedCursor(MOVE_CURSOR));
			setToolTipText("Drag to move; double-click to maximise or restore");
			Drag mouse = new Drag()
			{
				@Override
				public void mousePressed(MouseEvent e)
				{
					if (isLeftMouseButton(e))
					{
						grab(e);
					}
				}

				@Override
				public void mouseDragged(MouseEvent e)
				{
					if (grab == null)
					{
						return;
					}
					if (maximised)
					{
						Canvas canvas = watchedCanvas;
						if (canvas == null || !canvas.isShowing())
						{
							return;
						}
						Rectangle restored = fit(relative, onScreen(canvas));
						double along = (grab.x - start.x) / (double) max(1, start.width);
						start = new Rectangle(
							grab.x - (int) (restored.width * along),
							start.y,
							restored.width,
							restored.height);
						maximised = false;
					}
					Point now = e.getLocationOnScreen();
					setFromScreen(new Rectangle(
						start.x + now.x - grab.x,
						start.y + now.y - grab.y,
						start.width,
						start.height));
				}

				@Override
				public void mouseClicked(MouseEvent e)
				{
					if (e.getClickCount() == 2)
					{
						toggleMaximised();
					}
				}
			};
			addMouseListener(mouse);
			addMouseMotionListener(mouse);
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			g.setColor(FRAME);
			g.fillRect(0, 0, getWidth(), getHeight());
			paintTopGrip(g, getWidth(), getHeight());
		}
	}

	private class Resizer extends Drag
	{
		private final JComponent root;
		private int edges;

		Resizer(JComponent root)
		{
			this.root = root;
		}

		/** Bits: 1 left, 2 right, 4 top, 8 bottom. */
		int edgesAt(Point p)
		{
			int corner = EDGE * 4;
			int w = root.getWidth();
			int h = root.getHeight();
			return (p.x < EDGE || (p.x < corner && p.y >= h - corner) ? 1 : 0)
				| (p.x >= w - EDGE || (p.x >= w - corner && p.y >= h - corner) ? 2 : 0)
				| (p.y < 3 ? 4 : 0)
				| (p.y >= h - BOTTOM || (p.y >= h - corner && (p.x < corner || p.x >= w - corner)) ? 8 : 0);
		}

		@Override
		public void mouseMoved(MouseEvent e)
		{
			int at = edgesAt(e.getPoint());
			root.setCursor(getPredefinedCursor(at < CURSORS.length ? CURSORS[at] : DEFAULT_CURSOR));
		}

		@Override
		public void mouseExited(MouseEvent e)
		{
			if (grab == null)
			{
				root.setCursor(getDefaultCursor());
			}
		}

		@Override
		public void mousePressed(MouseEvent e)
		{
			edges = edgesAt(e.getPoint());
			if (edges != 0 && isLeftMouseButton(e))
			{
				grab(e);
			}
		}

		@Override
		public void mouseDragged(MouseEvent e)
		{
			if (grab == null)
			{
				return;
			}
			Point now = e.getLocationOnScreen();
			int dx = now.x - grab.x;
			int dy = now.y - grab.y;
			Rectangle r = new Rectangle(start);
			if ((edges & 1) != 0)
			{
				int width = max(MIN_WIDTH, start.width - dx);
				r.x = start.x + start.width - width;
				r.width = width;
			}
			if ((edges & 2) != 0)
			{
				r.width = max(MIN_WIDTH, start.width + dx);
			}
			if ((edges & 4) != 0)
			{
				int height = max(MIN_HEIGHT, start.height - dy);
				r.y = start.y + start.height - height;
				r.height = height;
			}
			if ((edges & 8) != 0)
			{
				r.height = max(MIN_HEIGHT, start.height + dy);
			}
			setFromScreen(r);
		}
	}
}
