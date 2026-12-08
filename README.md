<div align="center">

# NearMeet 📍⚡
### Find, host and join small meetups happening near you

[![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF.svg?style=flat&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Android](https://img.shields.io/badge/Android-7.0+_(API_24+)-3DDC84.svg?style=flat&logo=android&logoColor=white)](https://developer.android.com)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack_Compose-4285F4.svg?style=flat&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Firebase](https://img.shields.io/badge/Backend-Firebase_(free_Spark_plan)-FFCA28.svg?style=flat&logo=firebase&logoColor=black)](https://firebase.google.com)
[![Gemini](https://img.shields.io/badge/AI-Gemini_via_Firebase_AI_Logic-8E75B2.svg?style=flat&logo=googlegemini&logoColor=white)](https://firebase.google.com/docs/ai-logic)

*See what's on within 10 km, RSVP in one tap, or host your own meetup in under a minute.*

[Features](#-features) • [How it works](#-how-it-works) • [Architecture](#-architecture) • [Getting started](#-getting-started) • [Security](#-security-rules) • [Limitations](#-known-limitations)

</div>

---

## 🌟 Overview

**NearMeet** is an Android app for casual, local meetups: a board-game night at a café, a morning run, a jam session. You see what's happening nearby on a feed and a live map, RSVP, chat in the comments, and get notified when something changes.

It is built with **Kotlin + Jetpack Compose** on **Firebase's free Spark plan**:

- **No server of its own.** The app talks directly to Firebase, and [`firestore.rules`](firestore.rules) is what keeps the data honest.
- **No credit card and no paid APIs.** The maps are free OpenStreetMap tiles. The AI runs on Gemini's free tier, through Firebase. Notifications work without Cloud Functions.

---

## ⚡ Features

### 🔍 Discover
- A feed of upcoming and live meetups **within 10 km**, ranked by hype score, then distance.
- A **"Top pick near you"** card. Filter chips for *Trending*, *Starting Soon* and six categories:
  - Drinks & Social
  - Coffee & Work
  - Active & Sports
  - Foodies
  - Live Music
  - Art & Design
- Text search over titles, descriptions and venues.
- **Ask NearMeet AI**: describe what you feel like ("something chill tonight") and Gemini picks matching meetups **from the real nearby list only**. It won't invent events, and it skips meetups that are full.

### 📡 Live Radar (map)
- A **MapLibre** map with free **[OpenFreeMap](https://openfreemap.org)** tiles. No Google Maps key and no billing.
- Pins for nearby meetups, your own position, and one-tap **walking directions**.

### 🔥 Hype Radar
- Three rankings: **Top Hype**, **Most Going** and **This Weekend**, with a 0–100 hype bar for each meetup.
- **Hype score = 3 × people going + 1 × comments, capped at 100.** It's earned only from real activity and enforced by the security rules ([details](#-how-it-works)).

### ✍️ Hosting a meetup
- **Instant** (starts in 30 min, 1 h, 2 h or 3 h) or **Planned** (date and time picker).
- Pick the spot on the map, add a venue name, categories and a **cover photo**. The photo is compressed on the phone to about 250 KB and stored in Firestore, so there's no paid Cloud Storage.
- **Write with AI**: Gemini drafts a description from your title, time, place and notes, and suggests categories.
- **Max guests** (optional, 1–1000): shows "8/10 going" and "2 spots left", and RSVPs stop when it's full.
- **Ask to join** (optional): people send requests, and you **approve or decline** each one.
  - Until they're approved, people see only a rough area (about 1 km).
  - The exact spot is stored separately, and only you and approved guests can read it.
- **Remove a guest** from any meetup. They're told they were removed and can't RSVP or ask to join again.
- Edit or delete your meetup at any time. People going are notified when the **time or place changes** or the meetup is **cancelled**.

### 👥 Meetup page
- **RSVP**, add to calendar, walking directions, share.
- **Who's going**: the guest list shows names only; emails are never shown.
- **Comments** that update live. Edit or delete your own; hosts can delete any comment on their meetup.

### 🚩 Safety: report and block
- **Report** any meetup or comment, with a reason, optional details and an option to also block the person. Reports keep a copy of the content and go to a write-only `reports` collection that's reviewed in the Firebase console.
- **Block** anyone from a meetup or comment menu. You stop seeing their meetups, comments, join requests and notifications. The rules stop them from RSVPing, asking to join, commenting on or notifying you about your meetups. They aren't told.
- **Profile → Blocked people** lists everyone you've blocked, with Unblock.

### 🔔 Notifications (no server, no card)
- Each user has an **inbox** in Firestore. Whoever causes something writes a notice into the recipient's inbox:
  - an RSVP, comment or join request notifies the host
  - an update, cancellation, approval, decline or removal notifies the guest
- The recipient's phone picks notices up **live while the app is open**, and through a **WorkManager background check about every 15 minutes** when it's closed.
- The background check also reminds you about meetups you're going to that start within the hour.
- In-app inbox with an unread badge on the bell.

### 👤 Account
- **Email/password** or **Google sign-in** (Credential Manager), plus password reset.
- **Profile**: the meetups you're hosting and going to, and edit your name.
- **Delete account**: removes your meetups, RSVPs, comments, inbox and profile, then your login.

### 🛡️ Robustness
- Works offline for writes. Meetups, edits and comments are saved on the phone and sent when you reconnect, so a spinner never hangs.
- Location and notification permissions are asked only after sign-in, one at a time.
- Real location: the app always tries for a fresh GPS fix first. It falls back to the last known position only if that fails.

---

## 🧠 How it works

| Question | Answer | Code |
|---|---|---|
| How are "nearby" meetups found? | Firestore has no radius query, so the app asks for a **latitude band** (±10 km), then filters by true (haversine) distance and drops ended meetups on the phone. | `FirebaseRepository.getNearbyEvents` |
| How is hype calculated? | +3 per RSVP or approval, −3 on cancel or removal, +1 per comment, clamped to 0–100. Updated inside a **transaction**; the rules reject any other change. | `FirebaseRepository.kt` (`HYPE_PER_RSVP`, `toggleRsvp`, `addComment`), `firestore.rules` (`hypeMovedBy`) |
| How can two people not both take the last spot? | The RSVP is a Firestore **transaction** that re-reads the count, and the rules refuse joins beyond `capacity`. | `toggleRsvp`, rules `isRsvpToggle` |
| How do notifications work without a server? | The sender writes into `users/{uid}/notifications`. The rules only allow notices that make sense, such as RSVPs and comments to the host, or updates to people going. `InboxWorker` shows them. | `notify()`, `notifications/InboxWorker.kt` |
| How is the "Ask to join" location kept private? | The public event stores a point rounded to 2 decimals (about 1.1 km) and no venue. The real spot is in `events/{id}/private/spot`, readable only by the host and attendees. | `contentFields`, `toEventWithSpot`, rules `match /private` |
| Where does the AI run? | Google's **Gemini** model, called through **Firebase AI Logic** (Gemini Developer API, free tier), protected by **App Check**. Responses use a JSON schema, so the app gets structured data. | `network/AiClient.kt` |

---

## 🏗 Architecture

```mermaid
graph TD
    UI["Jetpack Compose UI<br/>(Bauhaus-style Material 3 theme)"] --> State["AppState (MainActivity)"]
    State --> Loc["LocationHelper<br/>Fused Location"]
    State --> Repo["FirebaseRepository"]
    State --> AI["AiClient<br/>Firebase AI Logic → Gemini"]
    Worker["InboxWorker<br/>WorkManager, ~15 min"] --> Repo

    Repo --> Auth["Firebase Auth<br/>Email/Password + Google"]
    Repo --> FS["Cloud Firestore"]
    FS --> Users["users/{uid}<br/>+ notifications"]
    FS --> Events["events/{id}"]
    Events --> Sub["comments · attendees · requests · private/spot"]
    FS --> Images["event_images/{id}"]

    Map["Live Radar / maps"] --> OSM["MapLibre + OpenFreeMap"]
    AI --> AppCheck["Firebase App Check<br/>Play Integrity / debug token"]
```

### Firestore data

| Path | Holds | Who can read |
|---|---|---|
| `users/{uid}` | name, email | only that user |
| `users/{uid}/notifications` | inbox notices | only that user |
| `users/{uid}/blocked/{otherUid}` | people this user blocked | only that user (the rules check whether an entry exists) |
| `reports/{id}` | reports of meetups and comments | nobody in the app; the developer reviews them in the Firebase console |
| `events/{id}` | meetup details, attendee ids, counts, hype, guest limit, `requires_approval`, `banned` | signed-in users |
| `events/{id}/attendees/{uid}` | guest list (name only) | signed-in users |
| `events/{id}/comments` | comments | signed-in users |
| `events/{id}/requests/{uid}` | "Ask to join" requests | the requester and the host |
| `events/{id}/private/spot` | exact spot of an "Ask to join" meetup | the host and approved guests |
| `event_images/{id}` | compressed cover photo (bytes) | signed-in users |

### Tech stack

| Area | Technology |
|---|---|
| Language | Kotlin 2.3 (coroutines) |
| UI | Jetpack Compose, Material 3 (Compose BOM 2024.09.00), custom Bauhaus-style theme |
| Build | Android Gradle Plugin 8.5, compile/target SDK 34, min SDK 24 |
| Backend | Firebase (BoM 35.2.0): Authentication, Cloud Firestore, AI Logic, App Check |
| AI | Gemini Developer API via Firebase AI Logic (free tier) |
| Maps | MapLibre Android 11.5.2 + OpenFreeMap tiles |
| Location | Google Play Services Fused Location |
| Background work | WorkManager 2.9.1 |

---

## 📂 Project structure

```text
NearMeetProject/
├── android/
│   └── app/src/
│       ├── main/java/com/nearmeet/
│       │   ├── MainActivity.kt          # Navigation + AppState (feed, location, inbox)
│       │   ├── NearMeetApplication.kt   # App Check + notification channels
│       │   ├── firebase/                # FirebaseRepository: all reads/writes
│       │   ├── models/                  # Event, Comment, JoinRequest, AppNotification, Categories
│       │   ├── network/                 # AiClient (Gemini)
│       │   ├── notifications/           # InboxWorker, NotificationHelper
│       │   ├── ui/components/           # Cards, top/bottom bars, map, cover image
│       │   ├── ui/screens/              # Discover, Live Radar, Hype Radar, Create, Details, Inbox, Profile, Auth
│       │   ├── ui/theme/                # Colours, type, shapes
│       │   └── util/                    # Location, dates/distance/errors, images, Google sign-in
│       ├── debug/                       # App Check debug provider
│       └── release/                     # App Check Play Integrity provider
├── firestore.rules                      # Security rules (the "server-side" logic)
├── firestore.indexes.json
├── firebase.json / .firebaserc
└── README.md
```

---

## 🚀 Getting started

### Prerequisites
- Android Studio (recent version) with its bundled JDK
- An Android phone or emulator on **Android 7.0+ (API 24)**
- A free Firebase account (Spark plan, no billing)
- Node.js 20+ for the Firebase CLI (only needed to deploy the rules)

### 1. Clone
```bash
git clone https://github.com/Umashankar12345/NearMeetProject.git
cd NearMeetProject
```

### 2. Create the Firebase project
1. In the [Firebase Console](https://console.firebase.google.com/), create a project and add an **Android app** with package name `com.nearmeet`.
2. Download `google-services.json` into `android/app/`. It's git-ignored, so never commit it.
3. **Authentication**: enable **Email/Password** and **Google**.
   - For Google sign-in, add your debug **SHA-1** under *Project settings → Your apps → Add fingerprint*. Get it with `./gradlew signingReport` in `android/`. Then **download `google-services.json` again**.
4. **Firestore**: create a database.

### 3. Deploy the security rules
This step is required: the app relies on the rules, and several features (guest list, guest limit, ask to join) fail with the default rules.
```bash
npm install -g firebase-tools
firebase login
firebase use --add <your-project-id>
firebase deploy --only firestore
```

### 4. Turn on AI (optional)
1. Console → **AI Logic → Get started** → choose the **Gemini Developer API** (free).
2. Console → **App Check** → register the app with **Play Integrity**.
3. For debug builds, add a debug token: either copy it from Logcat (`Firebase App Check debug token`), or set your own in `android/local.properties` (git-ignored) and add the same value under **App Check → Manage debug tokens**:
   ```properties
   appcheck.debugToken=YOUR-UUID
   ```

### 5. Build and run
Open `android/` in Android Studio and press **Run**, or:
```bash
cd android
./gradlew assembleDebug        # Windows: .\gradlew.bat assembleDebug
```

---

## 🔒 Security rules

The app has no server, so [`firestore.rules`](firestore.rules) is the server-side logic. Highlights:

- **Profiles are private.** Only you can read your own profile, which holds your email.
- **Meetups are validated:**
  - Titles must be 3–80 characters and descriptions 10–2000.
  - Coordinates must be in range.
  - The guest limit must be 0–1000.
  - Only the host can edit or delete a meetup.
- **RSVPs:**
  - You can only add or remove yourself.
  - The count must match the list.
  - Hosts can't RSVP to their own meetup.
  - Joins stop when the meetup is full.
  - Joins are blocked on "Ask to join" meetups and for removed people.
- **Approvals and removals:** only the host can approve, and only someone with a pending request. A removal must also add the person to `banned`.
- **Hype can't be faked.** It only moves by the allowed step (+3, −3 or +1) and stays between 0 and 100.
- **Comments:**
  - Only the author can edit, and only the text.
  - The author or the host can delete.
- **Blocking:** anyone you've blocked can't RSVP to, ask to join, comment on or send notices about your meetups. Your block list is private.
- **Reports:** create-only. You can only file a report as yourself, with a known reason, and never about yourself. Nobody can read reports from the app.
- **Notifications:** only notices that fit the situation are allowed. For example, a comment can only notify the host, and an update can only reach people who are going.
- **Photos:** only the host can upload, and only up to 700 KB.

The rules were tested against the Firestore emulator with 86 allow/deny checks.

---

## ⚠️ Known limitations

- **Background notifications aren't instant.** Android decides when the ~15-minute check runs. Instant push would need Cloud Functions, which require a paid (Blaze) plan.
- **The nearby search scans a latitude band** and filters on the phone. That's fine at portfolio scale; thousands of meetups would need geohash queries.
- **Every meetup is assumed to last 3 hours.** There's no end-time field yet.
- **Shared links don't open the app.** Share sends text plus a maps link (no link for "Ask to join" meetups).
- **Removal is permanent** for that meetup; there's no un-ban yet.
- The name on comments and meetups comes from the app and isn't checked against the account by the rules.

## 🗺️ Roadmap

- App links (`https://<project>.web.app/e/<id>`) through free Firebase Hosting, so shared links open the meetup
- Waitlist when a meetup is full
- End time for meetups
- Browse another area on the map
- Email verification

---

## 📄 License

No license has been chosen yet. Until a `LICENSE` file is added, all rights are reserved by the authors.

<div align="center">
  <sub>Built with Kotlin, Compose and Firebase, on free tiers only.</sub>
</div>
