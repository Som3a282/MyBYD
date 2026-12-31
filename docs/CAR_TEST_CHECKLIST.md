# Car test: English + Arabic build (Sealion 06 EV, DiLink 5.0)

Test with the car standing in **P**, nobody near the windows, shade or trunk.
Write **works / wrong / nothing** next to each line. "Nothing" is a useful answer: this car model is
not one the original author tested, so commands may differ.

## 1. Install

The official BYDMate is signed with a different key, so it has to be removed first.
**That deletes its data.** To keep trips and settings: in the old app open *Settings > Data & Services*,
make a backup (it is saved in the Download folder), then restore it in the new app.

Computer and car on the same Wi-Fi or hotspot, wireless ADB on in the car. Replace `CAR_IP`.

```bash
~/Library/Android/sdk/platform-tools/adb connect CAR_IP:5555
```

Copy the backup to the computer and check that a `bydmate` backup file really arrived:

```bash
~/Library/Android/sdk/platform-tools/adb shell "ls -la /sdcard/Download" | grep -i bydmate
```

```bash
~/Library/Android/sdk/platform-tools/adb pull /sdcard/Download "$HOME/Downloads/BYD App/car-backup"
```

Only if the official app is installed, and only when you have that file:

```bash
~/Library/Android/sdk/platform-tools/adb uninstall com.bydmate.app
```

```bash
~/Library/Android/sdk/platform-tools/adb install -r "$HOME/Downloads/BYD App/apk/MyBYD-v1.2.0.apk"
```

Later builds only need the last command: they are signed with the same key and keep the data.

## 2. First start

1. Choose English or العربية in the first screen. Allow location, storage and microphone. Choose your car, **Sealion 06 EV · 78.72 kWh** under Imported: the battery fills in by itself. The currency is already EGP. Tap the home price tier printed on your electricity bill, and check the public AC and DC prices.
2. On the car's "Allow ADB debugging" window tick **Always allow** and tap **Allow**.
3. DiLink *Settings > General > Disable background Apps > MyBYD = **OFF***. Otherwise the car closes the app.
4. On the last first-run screen tap **Set up assistant** (later: *Assistant*). With internet on:
   language, then **Car commands only**, then the voice, then the speech model. The model starts downloading
   by itself (Arabic 30 MB, English 153 MB; the voice is about 145 MB more). This is needed once only.
5. In the next step press the wheel button you want to use, then say the test phrase.
6. *Settings > Status & Monitor*: turn on **Restore ADB after a reboot**. It needs the car connected to some Wi-Fi.

## 3. Screens

- [ ] Arabic: every screen reads right to left, no cut-off words, numbers are 1 2 3
- [ ] Switching Arabic/English in *Settings > Appearance* works at once
- [ ] The floating widget and the listening bubble look right in Arabic (not checked before this test)
- [ ] No Telegram or donation window, button or tile anywhere
- [ ] *Settings > Help & About > Check for updates now* (internet on) says there is no newer version
- [ ] Home shows real battery %, range, outside and inside temperature

## 4. Voice, with the internet OFF

Say each in Arabic and in English. If it misheard, note the text shown in *Assistant > Voice journal*.

| # | عربي | English | Result |
|---|---|---|---|
| 1 | افتح شباك السواق شوية | open the driver window a little | |
| 2 | اقفل شباك السواق | close the driver window | |
| 3 | افتح شباك الراكب نص | open the passenger window halfway | |
| 4 | افتح الشباك الخلفي الشمال شوية | open the rear left window a little | |
| 5 | افتح الشباك الخلفي اليمين شوية | open the rear right window a little | |
| 6 | اقفل كل الشبابيك | close all windows | |
| 7 | افتح الستارة | open the sunshade | |
| 8 | وقف الستارة (while it moves) | - | |
| 9 | اقفل الستارة | close the sunshade | |
| 10 | شغل التكييف | turn on the AC | |
| 11 | خلي الحرارة 22 | set the temperature to 22 | |
| 12 | خلي المروحة على 3 | set the fan to 3 | |
| 13 | اقفل التكييف | turn off the AC | |
| 14 | شغل تدفئة كرسي السواق على 2 | turn on driver seat heating to 2 | |
| 15 | اطفي تدفئة كرسي السواق | turn off driver seat heating | |
| 16 | شغل تهوية كرسي الراكب | turn on passenger seat ventilation | |
| 17 | وقف تهوية كرسي الراكب | turn off passenger seat ventilation | |
| 18 | شغل تدفئة المرايا | turn on mirror heating | |
| 19 | اطفي تدفئة المرايا | turn off mirror heating | |
| 20 | اقفل العربية (key with you) | lock the car | |
| 21 | افتح العربية | unlock the car | |
| 22 | كم نسبة شحن البطارية | what is the battery charge | |

Must do **nothing** to the car: "لا تفتح الشباك", "افتح الشباك اليمين" (does not say front or rear), normal talk.

**Do not use sentry mode in this build.** The app would change that car setting without first saving
its old value. That is fixed in a later build.

Check for each window that the window that moved is the one you named.

## 4a. Who is speaking (new in 1.2.0)

*Assistant > More*: turn on **Know who is speaking**. Windows closed, car in P, hands clear.
From each seat press the wheel button (or ask the driver to), then say the phrase:

- [ ] Driver: "open my window" / «افتح شباكي». The bubble is at the top left, the driver's window opens
- [ ] Front passenger: the same. Bubble top right, passenger's window
- [ ] Rear left: the same. Bubble lower left, rear left window
- [ ] Rear right: the same. Bubble lower right, rear right window
- [ ] "close my window" / «اقفل شباكي» from each seat
- [ ] From the back: "open the driver window" opens the driver's, not yours
- [ ] Two people talking at once: it asks "Which window?". Answer "rear left" / «ورا شمال»
- [ ] Ordinary commands are understood as well as with the option off
- [ ] The same with music, then with the fan high. While driving only a passenger tests it

## 4b. Greeting (new in 1.2.0)

*Assistant > More*: turn on **Greeting when the car starts** (the assistant and its spoken answers must be on).

- [ ] Start the car with the brake pressed: it says "Your car is ready to drive" once. Seconds after the start: ____
- [ ] Open the driver's door, wait half a minute, then start and drive off at once: it still says it
- [ ] Car on but not ready (no brake): it says nothing about being ready
- [ ] Turn off, wait a minute, start again: it says it again
- [ ] After a reboot with wireless ADB off it says "Welcome", then "ready to drive" once the car connection is back

## 4c. Wake up by voice (new in 1.2.0)

*Assistant > More*: turn on **Know who is speaking** and the voice wake-up. The car's own assistant (Xiaodi) must be off.

- [ ] "Hey BYD", 5 times from each seat. Woke up: driver __/5, passenger __/5, rear left __/5, rear right __/5
- [ ] "BYD" alone, 5 times from the driver's seat: __/5
- [ ] In one breath: "Hey BYD, open my window". The bubble is on your side and your window opens
- [ ] "Hey BYD", wait for the beep, then "close my window"
- [ ] Say "open my window", then "close it", from two different seats: each closes their own
- [ ] The same from the back with Android Auto / maps / music in front (the app not on screen)
- [ ] 10 minutes of music or radio, nobody calls it. Times it woke up by itself: ____
- [ ] Talk normally after it woke up: it stays quiet and closes after about 8 seconds
- [ ] A phone call: it does not wake up, and the other side hears you well

## 4d. English and Arabic together (new in 1.2.0)

Turn the option on and wait for the second model to download.

- [ ] Assistant in English: «افتح شباكي», then "close it"
- [ ] «يا بي واي دي» / "Hey BYD" followed by an Arabic command

## 5. After a reboot

- [ ] The app starts by itself
- [ ] The status line on Home says why control is off, if it is
- [ ] With Wi-Fi connected, control returns by itself. Seconds it took: ____
- [ ] The wheel button still opens the assistant
- [ ] Say "Hey BYD" the moment the pop-up closes, 5 times. Woke up: __/5
- [ ] «افتحي الشباك», «اقفليه», "How are you", «إزيك عامل إيه»: each is done or answered
- [ ] «افتحي فتحة السقف», «اقفل السقف», "open the sunroof", "close it": the sunshade moves
- [ ] «افتح السقف شوية»: the sunshade opens half way. Then "stop the sunroof" while it moves (half and stop were never tried on a car)
- [ ] "Hey BYD", then wait: it says "How can I help?". The same with the wheel button
- [ ] "Hey BYD, open my window" in one breath and with a short pause: the greeting must not cover the command
- [ ] «الجو نار», "it's freezing", «عايز أشوف السما», "it smells in here": done, or a question to answer with «أيوه» / "yes" / «لا»
- [ ] "I need to put my bags in the back": it asks about the trunk, say "no"
- [ ] «متفتحش الشباك»: nothing opens
- [ ] 10 minutes of normal talk in Arabic: false wake-ups __ . Then say "bye": it must not wake up
- [ ] Car off, lock it, wait 2 minutes. Open the door and wait 30 seconds without touching the brake: it must stay silent. Then start: it greets once READY shows. Note if it greeted before READY
- [ ] Car off and on again within 20 seconds: it greets
- [ ] Restart the screen, do **not** open MyBYD, wait two minutes and say "Hey BYD": it wakes up

## 6. Send back

- This list with results
- *Settings > Status & Monitor*: **Record logs**, repeat what failed, stop, then **Download log to phone (QR)**
- **Save fid catalog**: the list of controls this car has. It is the most useful file for fixing what does not work.

The log can hold places and trip data. Look at it before posting it anywhere public.
