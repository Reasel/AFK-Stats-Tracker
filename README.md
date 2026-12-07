# AFK Stats Tracker

This RuneLite plugin tracks mouse clicks during AFK sessions in Old School RuneScape.

![AFK Stats Tracker panel](panel-preview.png)

Tracked Stats:
- Consistency: A score from 0 to 100 showing how regular your click timing is. Higher scores mean more consistent intervals.
- Average Click Interval: The average time in milliseconds between clicks.
- Average Click Distance: The average distance the mouse moves between clicks, as a percentage of the game canvas diagonal (0–100%).
- Session: Live elapsed time and click count while a session is running.

Use it to compare AFK activities and training methods, the same way you track DPS or kills/hr.

## Auto-Tracking & Session Timeline

With **Auto-track clicks** enabled (on by default), the plugin records every click while you're logged in, so you never have to remember to press Start. Open the timeline with the **Timeline** button (popup over the game) or **In Window** (a separate window), or bind a hotkey in the plugin settings.

The timeline shows the whole run: click intervals over time, logged-out gaps, and draggable **Start** and **End** markers. Stats update live for the range you select, and **Save Session** stores that range in your session history. Turn **Live** off to freeze the view at the current moment while tracking keeps going in the background. Auto-tracked data stays in memory until you clear it or close RuneLite.

![Auto-tracking clicks with the timeline open over the game](timeline-popup.png)

Open the same timeline in its own resizable window with **In Window**:

![Session timeline in a separate window](timeline-window.png)

## Session History

Session history shows your most recent sessions first. Click a session name to rename it. Sessions can be copied to clipboard or deleted (with confirmation). The Start/Stop buttons and live stats stay pinned in place; only the history list scrolls when it grows long.

## Community Stats Site

Share your sessions and compare against everyone else's at [afk.statstracker.workers.dev](https://afk.statstracker.workers.dev/). Click the upload icon on a session (or **Upload ↗** in the timeline) to open the Submit page with the session already filled in, then press Submit. You can also copy a session as JSON (copy icon → Copy JSON) and paste it manually. Browse charts of consistency, click interval, and distance across activities. The "View community stats" link at the bottom of the plugin panel opens the site.

## Wiki Guide

See the [AFK Activity Tracker Guide](https://oldschool.runescape.wiki/w/Guide:AFK_Activity_Tracker) on the Old School RuneScape Wiki for a detailed breakdown of the tracked metrics, interactive scatter plots comparing activities, and aggregated averages across activity groups like Bankstanding, Fishing, and Salvaging.
