# NearMeet

Discover and host meetups happening around you. Android app built with Kotlin + Jetpack Compose on Firebase.

## Architecture

| Layer | Tech |
|---|---|
| App | Kotlin, Jetpack Compose, Material 3 (`android/`) |
| Auth | Firebase Authentication (email + password) |
| Data | Cloud Firestore: `users`, `events`, `events/{id}/comments` |
| Security | `firestore.rules` (repo root) |
| Maps | MapLibre + free OpenStreetMap tiles from [OpenFreeMap](https://openfreemap.org) (no API key, no billing) |
| AI server *(in progress)* | Small Node server in `backend/` for Claude-powered features |

All data access goes through `android/app/src/main/java/com/nearmeet/firebase/FirebaseRepository.kt`.
Nearby search queries a latitude band in Firestore, then filters by real distance (10 km) and drops ended events on the device.

## Features

- Sign up, log in, password reset
- Discover feed: search, category and "starting soon" filters, top pick, pull to refresh
- Live Radar: real map (OpenStreetMap) with tappable pins, range filters and walking directions
- Hype Radar: rankings by hype score (RSVPs + comments), most going, this weekend
- Event details: RSVP, comments, share, add to calendar, walking directions
- Create meetups: instant (starts in 30 min to 3 h) or planned (date + time picker), spot chosen on a map

## Running it

1. **Firebase project.** Create one (or use the existing one), add an Android app with package `com.nearmeet`,
   and put `google-services.json` in `android/app/` (it's git-ignored).
   - Authentication â†’ enable **Email/Password**
   - Firestore â†’ create a database
2. **Deploy the security rules:**
   ```sh
   npm install -g firebase-tools
   firebase login
   firebase deploy --only firestore
   ```
3. **Build:** open `android/` in Android Studio, or run `./gradlew assembleDebug`. Use JDK 17â€“21
   (AGP 8.5's lint crashes on JDK 25).
4. **Demo data:** in a debug build, sign in and tap **Add demo meetups (debug)** on the empty Discover screen.
   It creates sample meetups around your current location.

Unit tests: `./gradlew testDebugUnitTest`

## Roadmap

- Profile screen (my events, my RSVPs, edit / delete, account deletion)
- Event cover photos (Firebase Storage)
- AI server: Claude descriptions and auto-tags, authenticated with Firebase ID tokens
- Push notifications (FCM)
