<div align="center">

# NearMeet 📍⚡
### Real-Time Hyperlocal Social Discovery & Meetups

[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7F52FF.svg?style=flat&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Android](https://img.shields.io/badge/Platform-Android_8.0+_(API_26+)-3DDC84.svg?style=flat&logo=android&logoColor=white)](https://developer.android.com)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack_Compose-4285F4.svg?style=flat&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Design-Material_3-7C4DFF.svg?style=flat)](https://m3.material.io)
[![Firebase](https://img.shields.io/badge/Backend-Firebase_Serverless-FFCA28.svg?style=flat&logo=firebase&logoColor=black)](https://firebase.google.com)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

*Discover what's happening around you right now. Spontaneous gatherings, live events, indie gigs, and urban meetups powered by real-time sentiment telemetry and radar maps.*

[Features](#-key-features) • [Architecture](#-architecture) • [Getting Started](#-getting-started) • [Security & Rules](#-security--data-rules) • [AI Integration](#-ai-features-gemini) • [Roadmap](#-roadmap)

---

</div>

## 🌟 Overview

**NearMeet** is a modern, zero-backend Android application designed to eliminate social coordination friction. Using device geolocation, real-time foot-traffic telemetry, and generative AI, NearMeet illuminates active gathering hotspots within walking or biking distance.

Built from the ground up with **Kotlin**, **Jetpack Compose**, and a 100% free-tier serverless **Firebase** ecosystem, the app requires **no credit card, no paid APIs, and no central Node/SQL server** to run at scale.

---

## ⚡ Key Features

### 📡 1. Live Radar Map
- **Interactive OpenStreetMap Tiles**: Native map rendering via MapLibre and [OpenFreeMap](https://openfreemap.org) without Google Maps API billing or key restrictions.
- **Dynamic Hotspot Pins**: Visualizes nearby meetups with interactive pin states, category indicators, and distance tags.
- **Micro-Distance Filtering**: Filter hotspots by *Within 500m*, *1 mile*, *Walking Only*, or *Biking*.
- **Integrated Navigation**: One-tap walking and transit directions.

### 🔥 2. Hype Radar & Velocity Metrics
- **Real-Time Sentiment Velocity**: Dynamic hype algorithm calculating event buzz (0–100%) based on RSVP momentum, comment frequency, and proximity.
- **Density Surge Graph**: Custom Canvas-rendered density curves highlighting "Spike of the Hour" surges.
- **Ranked Discovery**: Dedicated feeds for *Top Hype Right Now*, *Spiking Fast*, *Hidden Gems*, and *Weekend Plans*.

### 🔍 3. Discover Feed & AI Search
- **AI Vibe Match**: Surface trending event clusters matching local weekend drop momentum.
- **Natural Language Discovery ("Ask AI")**: Ask conversational queries (e.g. *"quiet study spot with coffee tonight"* or *"casual rooftop with live music"*); powered by on-device Google Gemini via Firebase AI Logic.
- **Quick Category Filters**: Instant switching between *Trending Today*, *Starting Soon*, *Casual Meetups*, *Live Music & DJ*, *Fitness & Run*, and *Creative Workshops*.

### ✍️ 4. Meetup Creation & Host Controls
- **Dual Creation Modes**:
  - **Instant Meetups**: Starting within 30 minutes to 3 hours with immediate geofence radar broadcasts.
  - **Planned Events**: Future date/time picker with RSVP confirmations and calendar export.
- **"Write with AI" Assist**: Automatic high-vibe title and description generation with category tagging via Gemini.
- **Zero-Storage Media Handling**: Device-side JPEG image compression (≤ ~250 KB) stored directly in Firestore, bypassing paid Cloud Storage buckets.
- **Host Management**: In-place editing, cancellation, and meetup removal with cascade cleanup.

### 👥 5. Community & Profile
- **Threaded Buzz**: Live comment sections for each event.
- **Instant RSVP**: Atomic Firestore transaction ensuring real-time attendee counters and hype increments.
- **Google Sign-In & Credential Manager**: Seamless authentication alongside classic Email/Password support.
- **User Privacy & GDPR**: One-click account deletion automatically purges all hosted meetups, RSVPs, and user comments.

---

## 🏗 Architecture

NearMeet adopts a clean, reactive architecture with unidirectional data flow (UDF) powered by Jetpack Compose and coroutines.

```mermaid
graph TD
    UI[Jetpack Compose UI\nMaterial 3] --> VM[AppState / Screen State]
    VM --> Helper[LocationHelper\nFusedLocationProviderClient]
    VM --> Repo[FirebaseRepository]
    VM --> AI[AiClient\nFirebase AI Logic + Gemini]
    
    Repo --> Auth[Firebase Authentication\nEmail/Password + Google Credential Mgr]
    Repo --> FS[Cloud Firestore]
    FS --> Users[users/{uid}]
    FS --> Events[events/{id}]
    FS --> Comments[events/{id}/comments]
    
    Map[LiveRadarMapScreen] --> OSM[OpenFreeMap / MapLibre]
    AI --> AppCheck[Firebase App Check\nPlay Integrity / Debug Token]
```

### Tech Stack

| Domain | Technology | Description |
|---|---|---|
| **Language** | Kotlin 1.9.x | 100% Coroutines & Flow |
| **UI Toolkit** | Jetpack Compose | Material 3, Adaptive Layouts, Compose BOM 2024.09.00 |
| **Image Loading** | Coil Compose | Fast asynchronous image decoding |
| **Location** | Play Services Location | `FusedLocationProviderClient` with balanced accuracy |
| **Maps** | MapLibre + OpenFreeMap | Free vector tiles, zero billing or quota limits |
| **Backend & DB** | Cloud Firestore | Serverless NoSQL, Realtime Bounding-Box Geo Queries |
| **Authentication** | Firebase Auth | Credential Manager, Google Sign-In, Email/Password |
| **AI Intelligence** | Firebase AI Logic | Gemini Developer API (`gemini-4-hydrogen` free tier) |
| **App Security** | Firebase App Check | Device integrity verification for AI & database access |

---

## 📂 Project Structure

```text
NearMeetProject/
├── android/
│   ├── app/
│   │   ├── src/main/
│   │   │   ├── java/com/nearmeet/
│   │   │   │   ├── firebase/          # FirebaseRepository data access layer
│   │   │   │   ├── models/            # Data models (Event, User, Comment, AI)
│   │   │   │   ├── ui/
│   │   │   │   │   ├── components/    # Reusable UI widgets (Radar, Badges, Cards)
│   │   │   │   │   ├── screens/       # Discover, LiveRadar, HypeRadar, Create, Auth
│   │   │   │   │   └── theme/         # Color palettes, typography, shapes
│   │   │   │   ├── util/              # LocationHelper, Formatters, ErrorUtils
│   │   │   │   └── MainActivity.kt    # Root single-activity navigation hub
│   │   │   ├── res/                   # Drawables, mipmaps, XML layout configs
│   │   │   └── AndroidManifest.xml
│   │   └── build.gradle.kts
│   ├── gradle/
│   └── build.gradle.kts
├── firestore.rules                    # Granular Firestore read/write security rules
├── firestore.indexes.json             # Composite query indexes
├── firebase.json                      # Firebase CLI configuration
└── README.md
```

---

## 🚀 Getting Started

### Prerequisites
- **Android Studio**: Hedgehog (2023.1.1) or newer
- **JDK**: Java 17 to Java 21 (recommended: `jbr-21`)
- **Android Device / Emulator**: Running Android 8.0+ (API level 26 or higher)
- **Firebase Account**: Free Spark plan (no billing required)

### Step 1: Clone the Repository
```bash
git clone https://github.com/Umashankar12345/NearMeetProject.git
cd NearMeetProject
```

### Step 2: Configure Firebase
1. Go to the [Firebase Console](https://console.firebase.google.com/) and create a project (e.g. `nearmeet-app`).
2. Add an **Android App**:
   - **Package name**: `com.nearmeet`
   - **Nickname**: `NearMeet`
3. Download the generated `google-services.json` and move it to:
   ```text
   NearMeetProject/android/app/google-services.json
   ```
4. Enable **Firebase Services**:
   - **Authentication**: Enable **Email/Password** and **Google** providers.
     - *Google Sign-in note*: Run `./gradlew signingReport` in the `android/` directory and paste your **SHA-1** fingerprint into *Project Settings > Your Apps > Add fingerprint*.
   - **Firestore Database**: Create a database (test mode or production mode).

### Step 3: Deploy Firestore Security Rules
Install the Firebase CLI and deploy the project's security rules:
```bash
npm install -g firebase-tools
firebase login
firebase use --add <your-firebase-project-id>
firebase deploy --only firestore
```

### Step 4: Configure App Check & Gemini AI *(Optional for AI Features)*
1. In Firebase Console, navigate to **AI Services → AI Logic → Get started** and choose the **Gemini Developer API** (Free Spark tier).
2. Navigate to **Security → App Check** and register your Android app.
3. For local debugging:
   - Run the app once.
   - Filter Logcat for `Firebase App Check debug token:`.
   - Copy the generated UUID and add it to **App Check → Apps → Manage debug tokens**.
   - *(Optional)* Add the token to `android/local.properties`:
     ```properties
     appcheck.debugToken=YOUR_DEBUG_TOKEN_UUID
     ```

### Step 5: Build & Run
Open the `android/` directory in Android Studio, or use the command line:

```powershell
# Windows PowerShell
$env:JAVA_HOME = "C:\Users\<user>\.jdks\jbr-21.0.11"
.\android\gradlew.bat -p android assembleDebug
```

```bash
# macOS / Linux
cd android
./gradlew assembleDebug
```

---

## 🔒 Security & Data Rules

The repository includes enterprise-grade, battle-tested [`firestore.rules`](firestore.rules):
- **User Isolation**: Users can only modify their own profile data (`/users/{uid}`).
- **Event Validation**: Strict string bounds for titles (3–80 chars), descriptions (10–2000 chars), and lat/long ranges.
- **Hype Tamper Protection**: Prevents arbitrary manipulation of event popularity metrics.
- **Transactional RSVPs**: Users can only toggle their own attendance; attendee counts must match the actual list size.
- **Comment Authenticity**: Comments can only be created by signed-in accounts and deleted by their respective authors.

---

## 🗺️ Geolocation Strategy

Because Cloud Firestore does not provide native geohash queries out of the box without third-party dependencies, NearMeet implements an efficient **bounding-box latitude band query**:

$$\Delta \text{lat} = \frac{R}{111.0 \text{ km}}, \quad \Delta \text{lng} = \frac{R}{111.0 \cdot \cos(\text{lat}_{\text{rad}})}$$

1. Queries Firestore with `whereGreaterThan("latitude", lat - latDelta)` and `whereLessThan("latitude", lat + latDelta)`.
2. Applies precise client-side Haversine filtering on longitude and distance within a 10 km radius.
3. Drops expired events automatically on-device.

---

## 📈 Roadmap

- [x] Complete Jetpack Compose Stitch UI & Theme system
- [x] Firebase Authentication (Email/Password + Google Sign-In)
- [x] Cloud Firestore live integration with zero seed data
- [x] Dynamic GPS detection & reverse geocoding
- [x] Gemini AI features (Write with AI + Search with AI)
- [ ] Push Notifications via Firebase Cloud Messaging (FCM)
- [ ] In-app direct messaging between meetup attendees
- [ ] Offline caching via Room database sync

---

## 🤝 Contributing

Contributions are welcome! Please feel free to submit a Pull Request.

1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

---

## 📄 License

Distributed under the MIT License. See `LICENSE` for more information.

<div align="center">
  <sub>Built with ❤️ for vibrant urban communities and spontaneous meetups.</sub>
</div>
