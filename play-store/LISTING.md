# NearMeet: Google Play listing

## 1. App name (max 30)
NearMeet: Local Meetups

## 2. Short description (max 80)
Find, host and join small meetups near you. RSVP in one tap and meet up.

## 3. Full description (max 4000)
NearMeet shows you what's happening around you right now: a board-game night at a café, a morning run, a jam session, a coffee-and-coding meetup. See meetups within 10 km on a feed and a live map, RSVP in one tap, and go.

DISCOVER WHAT'S NEARBY
• A feed of upcoming and live meetups near you, ranked by how popular they are
• Filters for Trending, Starting Soon, and categories: Drinks & Social, Coffee & Work, Active & Sports, Foodies, Live Music, Art & Design
• Search by title, description or venue
• Live map with every nearby meetup and one-tap walking directions

ASK NEARMEET AI
Not sure what to do? Describe the mood, like "something chill tonight" or "an outdoor activity this weekend", and the AI picks matching meetups from the real list near you. It never makes up events and skips meetups that are already full.

HYPE RADAR
See what's buzzing: Top Hype, Most Going and This Weekend. A meetup's hype score grows with every person who joins and every comment.

HOST IN UNDER A MINUTE
• Instant meetups (starting in 30 minutes to 3 hours) or planned ones for any date
• Pick the spot on the map, add a cover photo and categories
• "Write with AI" drafts a friendly description for you
• Set a guest limit so it never gets too crowded
• Ask to join: approve or decline each person. Until you approve someone, they see only the rough area, not the exact spot.
• Remove a guest if needed
• Edit or cancel any time. Everyone going is notified when the time or place changes.

TALK AND STAY IN THE LOOP
• See who's going
• Live comments on every meetup; edit or delete your own
• Notifications when someone joins, comments, asks to join, or when a meetup you're going to changes
• Reminders before meetups you're going to
• Add meetups to your calendar or share them with friends

PRIVATE BY DESIGN
• Your email is never shown to other users
• Your location is used on your phone to find meetups. It is not stored on our servers.
• Delete your account and all your data from the app at any time

SAFE COMMUNITY
• Report any meetup or comment in two taps
• Block anyone: you won't see their meetups or comments, and they can't join yours
• Hosts can remove guests and delete comments on their meetups

Stay safe: meet in public places and let a friend know where you're going.

## 4. Category
Social (alternative: Events)

Tags to pick in Play Console (up to 5): Social networking, Events, Meetups, Local, Community

## 5. Support email
2armanahmed1@gmail.com

## 6. Package id
com.nearmeet   (versionCode 1, versionName 1.0)

## 7–8. Graphics (in this folder)
- app-icon-512.png              (512×512)
- feature-graphic-1024x500.png  (1024×500)

## 9. Screenshots
6 phone screenshots in `screenshots/`, 1080×1920 (9:16), upload in this order:
01-discover, 02-live-radar, 03-meetup-page, 04-hype-radar, 05-create, 06-report-block.
(The raw phone captures were 1080×~2260, which breaks Play's "long side ≤ 2× short side" rule,
so each is scaled to 1920 tall and centred on the app's background colour.)

## 10. Privacy policy URL
https://nearmeet-9882b.web.app/privacy
Account deletion URL (Play asks for this separately): https://nearmeet-9882b.web.app/delete-account

## 11. App bundle
nearmeet-1.0-release.aab   (signed with the upload key; not in git)

---

## Data safety form (Play Console → App content → Data safety)
Data is encrypted in transit: Yes. Users can request deletion: Yes (in-app + URL above). No data is sold.

| Data type | Collected | Shared | Optional? | Purposes |
|---|---|---|---|---|
| Personal info → Name | Yes | No | Required | App functionality, Account management |
| Personal info → Email address | Yes | No | Required | Account management |
| Location → Precise location | Yes* | No | Optional | App functionality |
| Photos | Yes (meetup cover only) | No | Optional | App functionality |
| Messages → Other in-app messages (comments) | Yes | No | Optional | App functionality |
| Other user-generated content (meetups, RSVPs) | Yes | No | Optional | App functionality |
| App activity → App interactions | Yes | No | Required | Analytics |
| App info & performance → Diagnostics | Yes | No | Required | Analytics |
| Device or other IDs | Yes | No | Required | Analytics, Fraud prevention & security |

*Location is used on the device. The places of meetups you host are stored, so declare precise location as collected.
Data sent to Google (Firebase and Gemini) counts as processing by a service provider, which is not "sharing".

## User-generated content (UGC) policy: what the app has
- Report meetups (⋮ on the meetup page) and comments (⋮ on the comment), with reasons and an optional block.
  Reports land in Firestore → `reports` (only the developer can read them, in the Firebase console).
  Check them regularly; remove content by deleting the event or comment doc.
- Block users (meetup ⋮ menu, comment ⋮ menu); manage in Profile → Blocked people.
- Hosts can delete any comment on their meetup and remove guests.

## Other App content answers
- Ads: No
- Target audience: 18+ (the app is about meeting people in person)
- Content rating questionnaire: Social / communication. Users can interact and exchange content: Yes. Shares location with other users: No (only places of meetups). Digital purchases: No.
- App access: reviewers need an account. Create a test login (e.g. a reviewer account in Firebase Auth) and put the email and password under App access.
