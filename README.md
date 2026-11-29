# NearMeet

Discover and host meetups happening around you. Android app built with Kotlin + Jetpack Compose on Firebase.

## Architecture

| Layer | Tech |
|---|---|
| App | Kotlin, Jetpack Compose, Material 3 (`android/`) |
| Auth | Firebase Authentication (email + password) |
| Data | Cloud Firestore: `users`, `events`, `events/{id}/comments`, `event_images` |
| Photos | Compressed on the phone (≤ ~250 KB JPEG) and stored as Firestore bytes, so no paid Storage plan is needed |
| Security | `firestore.rules` (repo root) |
| Maps | MapLibre + free OpenStreetMap tiles from [OpenFreeMap](https://openfreemap.org) (no API key, no billing) |
| AI | Gemini via [Firebase AI Logic](https://firebase.google.com/docs/ai-logic) (Gemini Developer API, free Spark plan), called straight from the app and protected by App Check. No server. |

All data access goes through `android/app/src/main/java/com/nearmeet/firebase/FirebaseRepository.kt`.
Nearby search queries a latitude band in Firestore, then filters by real distance (10 km) and drops ended events on the device.

## Features

- Sign up, log in, password reset, Continue with Google (Credential Manager)
- Discover feed: search, category and "starting soon" filters, top pick, pull to refresh
- Live Radar: real map (OpenStreetMap) with tappable pins, range filters and walking directions
- Hype Radar: rankings by hype score (RSVPs + comments), most going, this weekend
- Event details: RSVP, comments, share, add to calendar, walking directions
- Create meetups: instant (starts in 30 min to 3 h) or planned (date + time picker), spot chosen on a map, optional cover photo
- Hosts can edit or delete their meetups
- **AI (Gemini):** "Write with AI" drafts or polishes a meetup description and suggests categories;
  "Ask AI" on Discover finds matching meetups from your real nearby feed ("something chill tonight")
- Profile: hosting / going lists (upcoming and past), rename, log out, delete account (removes your meetups, RSVPs and comments)

Everything runs on free tiers. No service in the project needs a credit card.

## Running it

1. **Firebase project.** Create one (or use the existing one), add an Android app with package `com.nearmeet`,
   and put `google-services.json` in `android/app/` (it's git-ignored).
   - Authentication → enable **Email/Password** and **Google**
   - Project settings → your Android app → **Add fingerprint**: paste the SHA-1 from
     `./gradlew signingReport` (needed for Google sign-in), then download `google-services.json` again
   - Firestore → create a database
2. **Deploy the security rules and indexes** (re-run whenever `firestore.rules` or `firestore.indexes.json` changes):
   ```sh
   npm install -g firebase-tools
   firebase login
   firebase deploy --only firestore
   ```
3. **AI features (Gemini, free):**
   - Firebase console → **AI Services → AI Logic → Get started** → choose **Gemini Developer API** (no billing).
   - Firebase console → **Security → App Check** → **Get started** / register the Android app
     (Play Integrity for release builds, with your release SHA-256).
   - For debug builds: run the app once and find `Firebase App Check debug token: …` in Logcat, then
     App Check → Apps → ⋮ → **Manage debug tokens** → add it. Each emulator/device has its own token.
   - The model name is in `AiClient.kt` (`gemini-4-hydrogen`, a no-billing model). Gemini models get
     retired, so if AI starts failing with "not found", switch to a current one from the
     [models list](https://firebase.google.com/docs/ai-logic/models).
4. **Build:** open `android/` in Android Studio, or run `./gradlew assembleDebug`. Use JDK 17–21.
5. **First run:** sign up, allow location, and tap **+** to host a meetup. The app ships with no sample data:
   everything you see comes from real users.

Unit tests: `./gradlew testDebugUnitTest`

## Roadmap

- Push notifications (FCM)
