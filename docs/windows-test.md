# Ten steps to test Kairos on your PC

Nothing in the Windows app has been seen on a real PC yet. These steps take about an hour, mostly waiting. After each one, note what you saw if it differs.

1. **Install.** Open this repository's Releases, "Kairos for Windows (latest)", and run `Kairos-Windows-Setup.exe`. If Windows warns, click **More info**, then **Run anyway**. *Expect:* the window opens, and the bottom left says `Windows 0.1.` and a number. Note the number.
2. **Keep it running.** Open Settings. *Expect:* **Closing the window keeps Kairos running** and **Start Kairos when I sign in** are already on. Close the window: the Kairos icon stays in the tray, and clicking it opens the window again.
3. **Programs.** Use three different programs for about two minutes each, then open Timeline. *Expect:* all three under Programs, with times close to what you did. A glance of under 10 seconds is meant to be ignored.
4. **Brave extension.** Follow [the install guide](brave-extension-install.md). *Expect:* Settings, Tracking says when the last message came and which site you are on.
5. **Websites.** Stay on two different sites for two minutes each. *Expect:* both under Websites on Timeline, and the time inside Brave adds up.
6. **Away and locked.** Leave the mouse and keyboard alone for 6 minutes. Later, lock the PC (Win+L) for 2 minutes. *Expect:* only about the first 3 quiet minutes are counted, and none of the locked time.
7. **A video.** Play a video with sound in Brave and do not touch anything for 6 minutes. *Expect:* all 6 minutes counted. If it stops at 3, your app or extension is older than that fix; say so.
8. **Sleep and restart.** Put the PC to sleep for 10 minutes and wake it. Then restart it. *Expect:* the sleep is not counted, Kairos starts by itself in the tray, and tracking carries on.
9. **Pause and never record.** Pause tracking from the tray for a minute, then switch it back on. In Settings, Tracking, add `notepad.exe` to **Programs never recorded** and use Notepad. *Expect:* neither shows on Timeline.
10. **Timeline and memory.** Click around the strip, move by day, week and month, and press **Today**. Close the window, open Task Manager and note how much memory Kairos uses. *Expect:* no errors, and yesterday (if you have one) opens.

## What to send back

- A screenshot of Timeline and one of Settings. Check them for anything private first.
- The version number from step 1 and the memory number from step 10.
- Anything that looked wrong, even small things.

Your records stay on the PC, in `%APPDATA%\Kairos`.
