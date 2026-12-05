# Changelog

What changed in each release. Newest first. "Unreleased" is everything
since the last release; it becomes the next version's notes.

## Unreleased (since v0.2)

- **Voice input works like a messenger's voice notes:** hold the mic and talk, let go to send. Slide left to throw it away, or slide up to lock it and talk hands-free, then tap Send or the bin. While you talk you see the time and the mic swells with your voice. After a minute it sends by itself.

## v0.2 (2026-12-05)

- **Edit items on the PC:** the ✎ button next to an item lets you change its text. Enter saves, Esc cancels.
- **Voice input through your home PC:** turn it on in the account sheet and add the PC's address. Then hold the mic next to the add field and say what to add. A quick "These items?" check adds them after 3 s unless you touch it to fix one. Without the home PC, voice input doesn't work.

## v0.1 (2026-12-04)

- **Shopping and to-do lists** on your phone: a Shopping and a To-do list to start, add your own, rename or delete them.
- **Add, tick, edit and delete items.** Tap an item to tick it, hold it to edit. Ticked items move to a folded "Done" section; "Clear done" empties it; swiping an item away can be undone.
- **Suggestions while you type:** the add field offers things you put on the list before; tap one to add it.
- **Sign in with Google to sync your lists** across your devices through the cloud. Works offline; changes upload when you're back online. Pull down to sync now. A dot on the account icon, on every screen, shows the sync state: green in sync, grey offline, amber when something needs you, like signing in again.
- **Named BarkBark Assistant** ("Assistant" under the icon, where the full name doesn't fit), with the BarkBark icon: an orange tile with a ticked box and the paw badge.
- **Dark look**, in the BarkBark suite's greys with orange as the accent.
- **Updates from GitHub:** the app looks for a new version once a day and offers it with what's new; "Check for updates" on the account sheet looks at once. "Update now" downloads it and Android installs it.
- **Your lists on the PC:** `tools\pc.ps1` opens them in the browser. Sign in with the same Google account to add, tick and delete items; the phone gets the changes at once.
- **Try it on Windows:** `tools\emulator.ps1 -Build` builds the app, starts an Android 17 emulator and opens the app in it.
