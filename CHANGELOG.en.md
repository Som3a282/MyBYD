# Changelog

All notable changes to MyBYD. The history of the original app is in docs/BYDMATE_CHANGELOG.en.md.

## [Unreleased]

## [1.3.1] - 2026-12-31

First release since 1.1.0. It also contains everything listed under 1.3.0 and 1.2.0 below, which were test versions.

### Added
- "Live 3D car" (Settings > Car & Tariffs): the Sealion 06 EV on the dashboard is drawn from the 3D model that BYD's own My Car app already keeps in the car. Swipe to turn it. Nothing of BYD's comes with MyBYD; without that app the pictures are shown.
- "Home or public?" is asked on the dashboard after an AC charge, so that it gets the right price.
- "I'm hot" and "I'm cold": the assistant asks for the temperature, then offers seat cooling or heating.
- "The window is foggy" / «الشباك مشبر» turns on the front defroster.
- A command inside a longer sentence is understood when it is said to the assistant.
- Sounds for locking: chimes, the car's own brand sound or a spoken phrase, from the outside speaker.
- Words that only sound like a command are put right: "fooled the mirrors" folds the mirrors.
- Well-known places in Egypt are recognised by their sound for navigation, and Waze can be chosen as the navigator.

### Changed
- "Hey BYD" is heard better on the road.
- The automatic theme is dark after sunset.
- A new call opens an empty pop-up instead of the previous command.

### Fixed
- "Set the AC at 24 degrees" sets the temperature, and turns the air conditioning on when it is off.
- "Stop" right after moving the sunshade stops it.
- The greeting is also said when you get in and press the brake quickly.

## [1.3.0] - 2026-12-30

### Added
- The assistant has its own place in the main menu, with a bot that shows when it listens, thinks and answers.
- Dashboard with a large picture of your own car. Pick the car in Settings > Car & Tariffs and its picture downloads once, then works without internet. The Sealion 06 EV comes with the app in sand, white and grey.
- The Sealion 06 EV on the dashboard opens its doors, windows and trunk when the real ones open. The model is a close relative of the car, the Sealion 8, so small details differ.
- Buttons under the car for the doors, windows, sunshade or sunroof, trunk, mirrors and climate. They show what the car reports, ask before unlocking or opening the trunk, and keep the same speed and Park limits as voice and automations.
- Fold and open the mirrors from the dashboard, in automations and by voice: "fold the mirrors", "open the mirrors", «اطوي المرايا», «افتح المرايا». They fold only with the car standing still.
- Set the cabin temperature from the dashboard, and by voice with "turn the temperature up" or "lower the temperature to 20 degrees".
- "Sound outside when locked" (Assistant > More, off by default): a short chime from the car's outside speaker once the car is off and locked, with a button to try it.
- Statistics: comparison with the same days of the period before, cost per km, time driving, average price per kWh, and how much was charged at home, on public AC and on fast DC.

### Changed
- New app icon.
- New look in the style of the car's own screens: dark graphite, a menu with names, larger text, fewer boxes.

### Removed
- The 2026 year button on the dashboard. The review is still in Settings.

### Fixed
- The menu follows the window when split screen changes its size.
- In Arabic, "70→59" and similar values no longer read backwards.

## [1.2.0] - 2026-12-29

### Added
- "Know who is speaking" (Settings > Assistant > More, off by default): the assistant listens on every seat's microphone and appears on the speaker's side of the screen.
- With it on, "open my window" and "افتح شباكي" work for whoever says them, from any seat. If the speaker is not clear, it asks which window.
- "Greeting when the car starts" (off by default): says that the car is ready to drive, or your own phrase.
- Wake up by voice (off by default): say "Hey BYD", alone or with the command in the same breath. It works without internet. The car's own assistant must be off.
- "Close it" / "اقفله" after "open my window" means the window of whoever says it.
- English and Arabic together (off by default): speak either language without changing the setting.
- "Understand free phrases": say "it's boiling in here" or «عايز أشوف السما» and a small AI model on the car works out what you mean, without internet. When it is not sure, or for the trunk, the locks and the drive modes, it asks first.
- "Stop the sunroof", "close the AC" and "don't open the window" are understood; after "thank you" or "goodbye" the assistant answers and goes.
- Everyday answers come at once, with a real pause at each full stop, and soft notes replace the beeps.
- Small talk without internet, in English and Arabic: "how are you", "thank you", "who are you", «إزيك عامل إيه».
- Arabic commands said to a woman work too: «افتحي الشباك», «اقفلي», «شغلي», and requests like «ممكن تفتح الشباك».

### Changed
- Sealion 06 EV: it has no sunroof, so every sunroof command now moves the sunshade, by voice, in automations and from buttons.
- Clearer spoken answers, and eight more English and Arabic voices to choose from.
- The assistant says "How can I help?" instead of the beep when you call it or press the button.
- New look for the assistant's pop-up.
- When a spoken message cannot start, the automation journal says why, for example that the voice is not downloaded yet.

## [1.1.0] - 2026-12-29

### Added
- Car list with the BYD models sold in Egypt, plus the imported Sealion 06 EV. Choosing one fills in the battery size.
- Egyptian pound as the default currency, with home price tiers and public charging prices checked in December 2026.
- AC charging away from home: its own price, and a choice of AC home, AC public or DC when you add or edit a charge.

## [1.0.0] - 2026-12-29

### Changed
- First version of MyBYD, based on BYDMate 5.3.0.
- English and Arabic app and assistant, with right-to-left layout and offline Arabic voice commands.
- Updates come from the MyBYD GitHub page.
- Removed: the Telegram bot, reports and buttons, and the donation windows and links.

[Unreleased]: https://github.com/Som3a282/MyBYD/compare/v1.3.1...HEAD
[1.3.1]: https://github.com/Som3a282/MyBYD/compare/v1.1.0...v1.3.1
[1.1.0]: https://github.com/Som3a282/MyBYD/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/Som3a282/MyBYD/releases/tag/v1.0.0
