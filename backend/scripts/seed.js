/**
 * Seeds demo accounts and sample events for local development and testing.
 *
 *   npm run seed                          # seed around the default points below
 *   npm run seed -- --lat 28.61 --lng 77.20   # also seed around your own location
 *
 * Safe to re-run: demo users are upserted and their old events are replaced.
 * Refuses to run when NODE_ENV=production unless --force is passed.
 */
const path = require('path');
require('dotenv').config({ path: path.resolve(__dirname, '..', '.env'), quiet: true });
const mongoose = require('mongoose');
const bcrypt = require('bcryptjs');
const User = require('../models/User');
const Event = require('../models/Event');

const DEMO_USERS = [
    { name: 'Demo User', email: 'demo@nearmeet.app', password: 'demo1234' },
    { name: 'Priya Sharma', email: 'priya@nearmeet.app', password: 'demo1234' },
];

// San Francisco = the app's fallback when location is off.
// Mountain View = the Android emulator's default GPS position.
const DEFAULT_POINTS = [
    { label: 'San Francisco', lat: 37.7749, lng: -122.4194 },
    { label: 'Mountain View (emulator default)', lat: 37.4220, lng: -122.0841 },
];

const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;

/** Builds a date `days` from today at local `hour:minute`. */
function at(days, hour, minute = 0) {
    const d = new Date();
    d.setDate(d.getDate() + days);
    d.setHours(hour, minute, 0, 0);
    return d;
}

// Offsets are in degrees (~0.01 deg = ~1 km), keeping every event inside the app's 5 km radius.
const TEMPLATES = [
    {
        title: 'Coffee & conversation',
        description: 'Casual meetup for anyone new to the neighbourhood. Grab a drink, say hi, and meet a few friendly faces. No agenda.',
        when: () => new Date(Date.now() + 3 * HOUR),
        dLat: 0.002, dLng: -0.003, tags: ['social', 'coffee', 'networking'], host: 1,
    },
    {
        title: 'Morning run club',
        description: 'An easy-paced 5 km loop followed by stretching. All paces welcome — nobody gets left behind. Bring water.',
        when: () => at(1, 7, 30),
        dLat: 0.006, dLng: 0.004, tags: ['fitness', 'running', 'outdoors'], host: 0,
    },
    {
        title: 'Board game night',
        description: 'We bring Catan, Codenames, Ticket to Ride and more. Beginners very welcome — we will teach you the rules.',
        when: () => at(2, 19, 0),
        dLat: -0.004, dLng: 0.002, tags: ['games', 'social', 'indoors'], host: 1,
    },
    {
        title: 'Intro to Kotlin & Jetpack Compose',
        description: 'A hands-on beginner workshop: build your first Android screen in under an hour. Bring a laptop with Android Studio installed.',
        when: () => at(4, 18, 30),
        dLat: 0.010, dLng: -0.008, tags: ['tech', 'workshop', 'learning'], host: 0,
    },
    {
        title: 'Community park clean-up',
        description: 'Help keep our park beautiful. Gloves, bags and snacks provided. Great for families and volunteers of all ages.',
        when: () => at(6, 9, 0),
        dLat: -0.012, dLng: -0.006, tags: ['volunteering', 'outdoors', 'community'], host: 1,
    },
    {
        title: 'Acoustic open mic',
        description: 'Sign up on the night for a 10-minute slot, or just come to listen. Guitars, vocals, poetry — everything goes.',
        when: () => at(10, 20, 0),
        dLat: 0.015, dLng: 0.012, tags: ['music', 'arts', 'nightlife'], host: 0,
    },
    {
        title: 'Weekend farmers market walk',
        description: 'Explore the local market together, try some samples and meet the growers. We meet at the main entrance.',
        when: () => at(13, 10, 0),
        dLat: -0.007, dLng: 0.014, tags: ['food', 'outdoors', 'local'], host: 1,
    },
];

function parsePoints(argv) {
    const points = [...DEFAULT_POINTS];
    const latIdx = argv.indexOf('--lat');
    const lngIdx = argv.indexOf('--lng');
    if (latIdx !== -1 || lngIdx !== -1) {
        const lat = parseFloat(argv[latIdx + 1]);
        const lng = parseFloat(argv[lngIdx + 1]);
        if (latIdx === -1 || lngIdx === -1 || Number.isNaN(lat) || Number.isNaN(lng)
            || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
            throw new Error('Pass both --lat and --lng as valid numbers, e.g. --lat 28.61 --lng 77.20');
        }
        points.push({ label: 'Custom location', lat, lng });
    }
    return points;
}

async function seed({ argv = process.argv.slice(2), log = console.log } = {}) {
    const points = parsePoints(argv);

    const users = [];
    for (const u of DEMO_USERS) {
        const password = await bcrypt.hash(u.password, await bcrypt.genSalt(10));
        const user = await User.findOneAndUpdate(
            { email: u.email },
            { name: u.name, email: u.email, password },
            { upsert: true, returnDocument: 'after', setDefaultsOnInsert: true }
        );
        users.push(user);
    }

    // Replace previous demo events so re-running keeps dates fresh and avoids duplicates.
    const removed = await Event.deleteMany({ created_by: { $in: users.map(u => u._id) } });

    const docs = [];
    for (const p of points) {
        for (const t of TEMPLATES) {
            docs.push({
                title: t.title,
                description: t.description,
                location: { type: 'Point', coordinates: [p.lng + t.dLng, p.lat + t.dLat] },
                date_time: t.when(),
                created_by: users[t.host]._id,
                tags: t.tags,
            });
        }
    }
    await Event.syncIndexes(); // ensure the 2dsphere index exists before $near queries
    await Event.insertMany(docs);

    log(`Seeded ${users.length} demo users and ${docs.length} events (replaced ${removed.deletedCount}).`);
    log('Locations: ' + points.map(p => `${p.label} (${p.lat}, ${p.lng})`).join('; '));
    log('\nDemo logins:');
    for (const u of DEMO_USERS) log(`  ${u.email}  /  ${u.password}`);
    return { users: users.length, events: docs.length };
}

module.exports = { seed, DEMO_USERS };

if (require.main === module) {
    (async () => {
        if (process.env.NODE_ENV === 'production' && !process.argv.includes('--force')) {
            console.error('Refusing to seed demo data with NODE_ENV=production (pass --force to override).');
            process.exit(1);
        }
        if (!process.env.MONGO_URI) {
            console.error('MONGO_URI is not set. Add it to backend/.env first.');
            process.exit(1);
        }
        try {
            await mongoose.connect(process.env.MONGO_URI);
            await seed();
        } catch (err) {
            console.error('Seeding failed:', err.message);
            process.exitCode = 1;
        } finally {
            await mongoose.disconnect();
        }
    })();
}
