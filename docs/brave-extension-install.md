# Installing the Kairos tab tracker in Brave

The extension tells the Kairos app on your PC which site is in front. It talks only to your own computer (127.0.0.1). Nothing goes to the internet. It also works in Chrome and Edge the same way.

Status: the extension exists (`extension/`), but the Kairos app on the PC does not listen for it yet (phase 3 step 2 wiring). Until then you can load it and use "Test the connection", but it will say it cannot reach Kairos.

## 1. Get the extension

Either:
- Download `Kairos-Brave-Extension` from the latest run of the "Browser extension" workflow under the repository's Actions tab, and unzip it into a folder you will keep (for example `C:\Kairos\extension`). Brave reads the files from there every time, so do not delete the folder.
- Or use the `extension/` folder from a copy of the repository.

## 2. Load it into Brave

1. Open `brave://extensions`.
2. Switch on **Developer mode** (top right).
3. Click **Load unpacked** and pick the folder that contains `manifest.json`.
4. Click the puzzle-piece icon in the toolbar and pin **Kairos tab tracker**.

Brave may show a "developer mode extensions" notice at startup. That is normal for an extension loaded this way.

## 3. Pair it

1. In the Kairos app open Settings, Browser, and copy the pairing code (this screen is not built yet; see the status above).
2. In Brave click the extension icon, then **Settings**.
3. Paste the code and press **Save**, then **Test the connection**.

Messages: "Connected to Kairos" is good. "pairing code is wrong" means copy it again. "Cannot reach Kairos" means the app is not running or the port differs (default 47821).

## 4. Choose what is recorded

- **Only the site name** (default): Kairos learns `github.com`, never the page.
- **Site, page path and title**: no `?query` or `#part`.
- **The whole address and title**.
- **Never record these sites**: one per line. `example.com` also covers `mail.example.com`; `*.example.com` covers only the sites under it. Put banks and anything private here.
- **Private windows** are not recorded. To record them, turn on "Allow in Private" for the extension on `brave://extensions` and tick the box in the extension settings. Most people should leave this off.

Nothing is sent while you are away from the keyboard for 3 minutes, while paused, or on pages that are not websites (settings pages, the new tab page, local files).

## 5. Check it works

Open the extension icon. It should say "Sending: <site>" while you browse. "Not paired yet" means step 3 is missing. "This page is not recorded" is expected on Brave's own pages and on blocked sites.

## Updating and removing

To update, replace the files in the same folder and press the reload arrow on `brave://extensions`. To remove, press **Remove** there. Your pairing code lives only in the extension and in the app's settings file, so remove both to start clean.
