# SANKALP (VOW)

A privacy-first Android app for keeping a 30-day commitment: plan the day, verify the work, and track UPI spending.

![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)
![Tests](https://img.shields.io/badge/unit%20tests-100%2B-success)
![Database](https://img.shields.io/badge/database-encrypted%20(SQLCipher)-informational)

---

## Overview

SANKALP turns a 30-day goal into a daily routine: the user commits to one goal, plans each day as tasks, proves the work was done, and tracks spending alongside it.

| User action | What the app does |
|---|---|
| Plans the day as tasks (e.g. "Maths, 45 min") | Stores the plan and freezes the goal for the 30-day contract |
| Works on a task | Runs a focus timer and requires notes or a camera photo as proof |
| Completes all tasks | Unlocks the day, awards XP and fills the 30-day grid |
| Pays with Paytm, PhonePe or Google Pay | Prompts "You made a payment from Paytm" and saves amount, payee and time from the notification |
| Reviews spending | Shows daily and monthly totals by app, merchant and category |

All data stays on the device in an encrypted database. No ads, no analytics, no tracking.

<p align="center"><img src="docs/screenshots/add-payment.png" width="300" alt="Adding a payment in the UPI Spend screen"></p>

---

## Features

### 1. 30-day contract
- Pick **one goal**. When you *arm* the contract, the goal is **frozen for 30 days**.
- Each day has tasks. A task only counts when its **proof gate** is passed: focus minutes + written notes (and an optional camera photo).
- Until the day's tasks are done, distracting apps you choose are **blocked** with a full-screen reminder (no Accessibility service needed).
- Finishing a day earns **XP**; using the emergency override leaves a visible **scar** on that day.
- A **30-day grid** shows your streak at a glance, and a **Future-Path briefing** writes tomorrow's plan from today's notes (lines starting with `next:`, unchecked TODOs).

### 2. UPI spend tracker
- **Automatic capture:** reads payment notifications from PhonePe, Paytm and Google Pay only (every other app's notifications are ignored before being read).
- **Payment prompt:** right after a UPI PIN screen closes, VOW asks *"You made a payment from …"*. Type `120 Sharma Store` straight into the notification and it is saved with the date and time.
- **Pick your apps:** choose any mix of PhonePe, Paytm, Google Pay and other UPI apps.
- **Dashboard:** month total, today's total, budget burn bar, split by app, top merchants and categories.
- **Smart categories:** Swiggy → Food, Uber → Transport, a person's name → Peer Transfer. Fix one and it remembers.

### 3. Study OS and Friends Circle
- Time-sliced study sessions with breaks, two brain games (Matrix Recall, Stroop Switch) with three levels, and a quick recall quiz.
- **Friends Circle (opt-in):** a weekly XP leaderboard with friend codes on Firebase. Only a nickname and a few numbers are shared, and leaving deletes your profile.

### 4. Home-screen widgets
- Today's tasks and today's spend, built with Jetpack Glance.

---

## Privacy by design

| Rule | How it is enforced |
|---|---|
| No SMS reading | `READ_SMS` / `RECEIVE_SMS` are stripped in the manifest with `tools:node="remove"` |
| Money data stays on the phone | Room database encrypted with **SQLCipher**; its key is wrapped by **Android Keystore** (StrongBox when available) |
| Only 3 payment apps are read | Package whitelist checked **before** a notification's text is touched |
| No screen reading | No Accessibility service, so banking and UPI apps keep working |
| Usage access only sees screen *names* | Used to notice that the UPI PIN screen closed, never what was on it |
| Proof photos are private | Taken with the camera into app-private storage; never uploaded |

---

## Architecture

```mermaid
flowchart LR
    subgraph UI["UI (Jetpack Compose)"]
        Today[Today] --- Grid[30-Day Grid] --- Spend[UPI Spend] --- Shield[Shield / Setup]
    end
    subgraph Logic["ViewModels + use cases (Hilt)"]
        VM[ViewModels] --> UC[VerifyTask / Briefing]
    end
    subgraph Data["Data (on device)"]
        Repo[Repositories] --> DB[(Room + SQLCipher)]
    end
    subgraph Android["Android services"]
        NL[Notification listener] --> Parser[UPI parser]
        Watch[Payment watcher] --> Prompt[Payment prompt]
        Engine[Contract engine + widgets]
    end
    UI --> Logic --> Data
    Parser --> Repo
    Prompt --> Repo
```

**Tech stack**

| Layer | Tools |
|---|---|
| Language | Kotlin 2.0, Coroutines, Flow |
| UI | Jetpack Compose, Material 3, Navigation Compose, custom design system ("Obsidian Signal") |
| Architecture | MVVM, repository pattern, Hilt dependency injection |
| Storage | Room, SQLCipher, Android Keystore, AndroidX Security |
| Background | NotificationListenerService, foreground service, WorkManager, UsageStatsManager |
| Widgets | Jetpack Glance |
| Cloud (optional) | Firebase Auth + Firestore (Friends Circle only) |
| Testing | JUnit 4, Robolectric, in-memory Room, coroutine tests |

---

## Project map

```
app/src/main/java/com/vow/app/
├── ui/              Screens: today, grid, spend, shield, editor, reward, study, friends
│   ├── components/  Reusable buttons, panels, text fields
│   └── theme/       Colours, fonts and spacing tokens
├── domain/          Business rules: verifying a task, writing tomorrow's briefing
├── data/            Room database, DAOs, repositories, encryption key provider
├── upi/             Payment capture: notification parser, categoriser, payment prompt
├── lock/            30-day contract engine, policy rules, setup checks
├── friends/         Optional Friends Circle (Firebase)
├── widget/          Home-screen widgets
├── admin/, boot/    Device admin and restart-after-reboot receivers
└── di/              Hilt modules
app/src/test/        Unit tests (UPI parser, dedup, contract policy, formatting, study rules…)
```

---

## Getting started

**You need:** Android Studio (Ladybug or newer) with JDK 17, and an Android phone or emulator on Android 8.0+.

```bash
git clone https://github.com/Vinay2ak/Sankalp.git
```

1. Open the folder in Android Studio and let Gradle sync.
2. *(Optional, for Friends Circle)* create a Firebase project, download `google-services.json` into `app/`, and paste `firestore.rules` into Firestore → Rules. The app builds and runs without it.
3. Press **Run ▶**, or build from a terminal:

```bash
gradle assembleDebug        # builds app/build/outputs/apk/debug/app-debug.apk
gradle testDebugUnitTest    # runs the unit tests
```

4. On the phone, open **Shield → Setup & health** and switch on **UPI notification access**, **Ask after each payment** and **Notifications**.

---

## Testing

100+ JVM unit tests cover the risky parts:
- **UPI parser** – real-looking PhonePe / Paytm / GPay texts, spam and cashback filtering, amounts like `₹1,23,456.70`.
- **Deduplication** – the same payment notified twice is saved once.
- **Payment detector** – a PIN screen closing is reported exactly once, even when event batches overlap.
- **Contract policy** – day rollover, overrides, scars and XP.
- **Design guard** – the UI only uses approved colours.

---

## Roadmap
- Read bank SMS alerts (opt-in) for payment apps that send no notification
- Export spend to CSV
- Play Store release build with R8 and signing

---

## Author

**Vinay** — Android developer
GitHub: [@Vinay2ak](https://github.com/Vinay2ak)
