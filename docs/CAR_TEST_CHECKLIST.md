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
~/Library/Android/sdk/platform-tools/adb install -r "$HOME/Downloads/BYD App/apk/MyBYD-v1.1.0.apk"
```

Later builds only need the last command: they are signed with the same key and keep the data.

## 2. First start

1. Choose English or العربية in the first screen. Allow location, storage and microphone. Choose your car, **Sealion 06 EV · 78.72 kWh** under Imported: the battery fills in by itself. The currency is already EGP. Tap the home price tier printed on your electricity bill, and check the public AC and DC prices.
2. On the car's "Allow ADB debugging" window tick **Always allow** and tap **Allow**.
3. DiLink *Settings > General > Disable background Apps > MyBYD = **OFF***. Otherwise the car closes the app.
4. On the last first-run screen tap **Set up assistant** (later: *Settings > Assistant*). With internet on:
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

Say each in Arabic and in English. If it misheard, note the text shown in *Settings > Assistant > Voice journal*.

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

## 5. After a reboot

- [ ] The app starts by itself
- [ ] The status line on Home says why control is off, if it is
- [ ] With Wi-Fi connected, control returns by itself. Seconds it took: ____
- [ ] The wheel button still opens the assistant

## 6. Send back

- This list with results
- *Settings > Status & Monitor*: **Record logs**, repeat what failed, stop, then **Download log to phone (QR)**
- **Save fid catalog**: the list of controls this car has. It is the most useful file for fixing what does not work.

The log can hold places and trip data. Look at it before posting it anywhere public.
