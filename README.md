# Karbona

An Android app for maintenance and installation technicians (air conditioning, cameras, networks). It shows the day's visits, and the technician does the whole job in it: checklist, photos, readings, parts, money, the customer's signature, and an Arabic PDF report to send on WhatsApp.

All of it works without internet. The name is Egyptian for a carbon copy: the technician keeps the original, and a copy goes to the office by itself when the network is back.

![Four Karbona screens](docs/screens.png)

[**Download the APK**](https://github.com/abdelrahmanzaher74/karbona/releases/latest) (Android 8 or later)

## Try it

Open the app and choose **افتح الشركة التجريبية** (Open the demo company). It needs no internet, no account and no server. To see the point of the app, turn on airplane mode first, finish a visit, and then turn the network back on. For English, tap **English** at the top of the first screen.

To try it with an office, run this on a computer with Java 17 or later, on the same Wi-Fi as the phone:

```bash
java -jar karbona-office.jar --demo
```

The [jar](https://github.com/abdelrahmanzaher74/karbona/releases/latest) is next to the APK. It prints the address of the office page, the office password, and a sign-in code for the phone. Without `--demo` it starts empty. From the source, the same command is `./gradlew :office:run --args="--demo"`.

## Features

- **Today**: customer, address (opens the map), phone (opens the dialler), job type and time. A visit is new, on the way, working, done, or not finished with a reason
- **The visit**: a checklist and readings that depend on the job type, photos before and after, notes, parts, labour, the amount collected, and a signature on the screen
- **The report**: a PDF made on the phone, in Arabic or English, with the photos and the signature in it
- **Last time**: what was done before for this customer and this device, and by whom
- **What was not sent**: a yellow office copy hangs on each visit until the office has all of it. The first screen always says how many visits and photos are still only on the phone
- **The office page**: add customers and visits, choose a technician, make sign-in codes, and read or print the finished reports

![The office page and the PDF report](docs/office.png)

## How sync works

The phone writes to its own database first, always. The same transaction adds a line to an outbox, with an id made on the phone.

1. The phone sends `POST /api/sync` with up to 20 waiting changes and the number of the last update it saw
2. The office saves them in one transaction and answers with the ids it has, and with everything newer than that number
3. Only then does the phone delete those ids from the outbox
4. Photos and signatures follow, one by one. A file's name is its SHA-256, so the office can check it, and sending it twice changes nothing

It can break at any of these steps. The next run repeats the last one, and the office ignores an id it has already seen. So a lost answer never makes a second report or a second payment.

What is inside a change never changes. If the technician writes more while it is being sent, that becomes a new change with a new id. An answer about the old one cannot hide the new one.

### When the phone and the office changed the same visit

The office owns the visit (customer, time, technician, note) and the technician owns the work. Most changes never meet. For the rest:

| What happened while the phone was offline | Result |
| --- | --- |
| The office changed the time or the note | The office's version is used, and the work stays as it is |
| The office cancelled the visit or gave it to someone else, and no work was done | The visit leaves the phone |
| The same, but the work had begun | The work wins. The visit goes back to that technician, and the office page says so |
| Two technicians both worked on it | Both reports are kept, and the office page asks someone to look |
| The visit is done and signed | Nobody can change it any more |

These rules are in [`core`](core/src/main/kotlin), and every one of them has a test.

## Privacy

- The app has no camera, location or storage permission. Photos come from the phone's own camera app, and the place where they were taken is removed
- Android cloud backup and phone-to-phone transfer are turned off for the app
- Plain `http` is accepted only for private addresses, such as `192.168.1.5`. Any other office address must use `https`
- A sign-in code works once, within seven days. A new code signs the old phone out, and the office can sign a lost phone out at any time
- The office is a program on your own computer. Nothing is sent to me or to anyone else

## How it is built

Kotlin, Jetpack Compose, Coroutines and Flow, Room, Hilt, WorkManager and OkHttp. The office uses the web server that comes with Java, and SQLite.

| Module | What is in it |
| --- | --- |
| `core` | Plain Kotlin with no Android: visit states, money, what a report says, the sync rules |
| `app` | The screens, the phone's database, photos, the PDF and the sending |
| `office` | The server and its web page. It shares `core` with the app, so both sides follow the same rules |

Money is kept in piastres as whole numbers, never as a decimal fraction. The PDF is drawn with Android's own text engine, which joins the Arabic letters and keeps numbers in the right order.

## Build and test

Open the folder in Android Studio, or:

```bash
./gradlew :app:assembleDebug
./gradlew :core:test :office:test :app:testDebugUnitTest
```

On the computer, the tests run the phone's real database against the real office server, with a connection that breaks on purpose:

- the connection is cut before the answer arrives
- the app is killed in the middle of sending
- the same batch arrives twice
- the office is down for a day

They also draw every screen in Arabic and in English, at normal size and with letters 1.6 times larger.

Then GitHub Actions starts Android 8 and Android 16 emulators next to a real office. One test does a visit from the first tap to the shared PDF, and another checks that the office received the report with its photos and signature. At the end, a [script](.github/try-release.py) installs the shrunken release build, turns on airplane mode, does a demo visit with the camera, restarts the app, and turns the network back on.

It was not tested on a physical phone yet.

## What it does not do

Left out on purpose: following technicians on a map, online payment, an app for customers, and stock.

Also good to know:

- No company uses it yet. It is a first version
- There are no notifications. The phone asks for new visits when it is opened, and about every 15 minutes in the background
- A visit has one device. For three air conditioners, add three visits
- The checklists are part of the app. The office cannot edit them yet
- Amounts are in Egyptian pounds only
- The office is made for one small company on one computer. It has one password, and backing up its `office-data` folder is up to you
- To reach the office from outside its Wi-Fi, you need your own `https` address in front of it. Without one, reports wait on the phone until it is back on the office network

## Licences

The app uses the [Alexandria](licenses/Alexandria-OFL.txt) and [Changa](licenses/Changa-OFL.txt) fonts under the SIL Open Font License. The people and companies in the demo are invented.
