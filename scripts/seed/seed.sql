-- Accounts, direct chats and groups. Message text is in messages.sql (same psql session, after this file).
-- Wipes ALL identity + chat rows.
-- 91 users (Indian and American names). Password for every account: root
-- dhyey.patel is the login to test with: 80 direct chats and 20 groups (100, the chat-list cap).
-- Message volume for those direct chats is set in messages.sql.
-- Hash is Argon2id m=19456, t=2, p=1, same encoder as processing-service.

\set ON_ERROR_STOP on

BEGIN;

TRUNCATE TABLE
    chat.attachments,
    chat.message_reactions,
    chat.messages,
    chat.uploads,
    chat.conversation_members,
    chat.conversations,
    identity.outbox_events,
    identity.device_sessions,
    identity.otp_challenges,
    identity.user_identities,
    identity.users
RESTART IDENTITY CASCADE;

CREATE TEMP TABLE people (
    n int PRIMARY KEY,
    handle text NOT NULL UNIQUE,
    display_name text NOT NULL,
    email text NOT NULL,
    user_id uuid
);

INSERT INTO people (n, handle, display_name, email) VALUES
    (1,  'priya.patel',       'Priya Patel',       'priya.patel@example.com'),
    (2,  'arjun.mehta',       'Arjun Mehta',       'arjun.mehta@example.com'),
    (3,  'ananya.desai',      'Ananya Desai',      'ananya.desai@example.com'),
    (4,  'rohan.iyer',        'Rohan Iyer',        'rohan.iyer@example.com'),
    (5,  'kavya.reddy',       'Kavya Reddy',       'kavya.reddy@example.com'),
    (6,  'dev.rao',           'Dev Rao',           'dev.rao@example.com'),
    (7,  'aditi.sharma',      'Aditi Sharma',      'aditi.sharma@example.com'),
    (8,  'neha.gupta',        'Neha Gupta',        'neha.gupta@example.com'),
    (9,  'rahul.joshi',       'Rahul Joshi',       'rahul.joshi@example.com'),
    (10, 'sneha.kulkarni',    'Sneha Kulkarni',    'sneha.kulkarni@example.com'),
    (11, 'varun.menon',       'Varun Menon',       'varun.menon@example.com'),
    (12, 'ishita.banerjee',   'Ishita Banerjee',   'ishita.banerjee@example.com'),
    (13, 'karan.kapoor',      'Karan Kapoor',      'karan.kapoor@example.com'),
    (14, 'meera.nair',        'Meera Nair',        'meera.nair@example.com'),
    (15, 'nikhil.verma',      'Nikhil Verma',      'nikhil.verma@example.com'),
    (16, 'diya.agarwal',      'Diya Agarwal',      'diya.agarwal@example.com'),
    (17, 'aman.malhotra',     'Aman Malhotra',     'aman.malhotra@example.com'),
    (18, 'pooja.khanna',      'Pooja Khanna',      'pooja.khanna@example.com'),
    (19, 'yash.bajaj',        'Yash Bajaj',        'yash.bajaj@example.com'),
    (20, 'tanvi.chopra',      'Tanvi Chopra',      'tanvi.chopra@example.com'),
    (21, 'harsh.bhat',        'Harsh Bhat',        'harsh.bhat@example.com'),
    (22, 'riya.shetty',       'Riya Shetty',       'riya.shetty@example.com'),
    (23, 'kunal.hegde',       'Kunal Hegde',       'kunal.hegde@example.com'),
    (24, 'nisha.pillai',      'Nisha Pillai',      'nisha.pillai@example.com'),
    (25, 'manav.bose',        'Manav Bose',        'manav.bose@example.com'),
    (26, 'anika.sen',         'Anika Sen',         'anika.sen@example.com'),
    (27, 'vivek.mukherjee',   'Vivek Mukherjee',   'vivek.mukherjee@example.com'),
    (28, 'shreya.ghosh',      'Shreya Ghosh',      'shreya.ghosh@example.com'),
    (29, 'aarav.das',         'Aarav Das',         'aarav.das@example.com'),
    (30, 'myra.chatterjee',   'Myra Chatterjee',   'myra.chatterjee@example.com'),
    (31, 'ishaan.nambiar',    'Ishaan Nambiar',    'ishaan.nambiar@example.com'),
    (32, 'kiara.iyer',        'Kiara Iyer',        'kiara.iyer@example.com'),
    (33, 'advait.nair',       'Advait Nair',       'advait.nair@example.com'),
    (34, 'navya.reddy',       'Navya Reddy',       'navya.reddy@example.com'),
    (35, 'dhruv.rao',         'Dhruv Rao',         'dhruv.rao@example.com'),
    (36, 'anvi.sharma',       'Anvi Sharma',       'anvi.sharma@example.com'),
    (37, 'reyansh.gupta',     'Reyansh Gupta',     'reyansh.gupta@example.com'),
    (38, 'vihaan.joshi',      'Vihaan Joshi',      'vihaan.joshi@example.com'),
    (39, 'aditya.kulkarni',   'Aditya Kulkarni',   'aditya.kulkarni@example.com'),
    (40, 'deepa.menon',       'Deepa Menon',       'deepa.menon@example.com'),
    (41, 'rajesh.banerjee',   'Rajesh Banerjee',   'rajesh.banerjee@example.com'),
    (42, 'sunita.kapoor',     'Sunita Kapoor',     'sunita.kapoor@example.com'),
    (43, 'vikram.patel',      'Vikram Patel',      'vikram.patel@example.com'),
    (44, 'pallavi.mehta',     'Pallavi Mehta',     'pallavi.mehta@example.com'),
    (45, 'isha.desai',        'Isha Desai',        'isha.desai@example.com'),
    (46, 'maya.brooks',       'Maya Brooks',       'maya.brooks@example.com'),
    (47, 'jordan.lee',        'Jordan Lee',        'jordan.lee@example.com'),
    (48, 'sam.walker',        'Sam Walker',        'sam.walker@example.com'),
    (49, 'emma.harris',       'Emma Harris',       'emma.harris@example.com'),
    (50, 'noah.bennett',      'Noah Bennett',      'noah.bennett@example.com'),
    (51, 'lucas.miller',      'Lucas Miller',      'lucas.miller@example.com'),
    (52, 'olivia.johnson',    'Olivia Johnson',    'olivia.johnson@example.com'),
    (53, 'liam.williams',     'Liam Williams',     'liam.williams@example.com'),
    (54, 'ava.brown',         'Ava Brown',         'ava.brown@example.com'),
    (55, 'ethan.davis',       'Ethan Davis',       'ethan.davis@example.com'),
    (56, 'sophia.wilson',     'Sophia Wilson',     'sophia.wilson@example.com'),
    (57, 'mason.moore',       'Mason Moore',       'mason.moore@example.com'),
    (58, 'mia.taylor',        'Mia Taylor',        'mia.taylor@example.com'),
    (59, 'james.anderson',    'James Anderson',    'james.anderson@example.com'),
    (60, 'charlotte.thomas',  'Charlotte Thomas',  'charlotte.thomas@example.com'),
    (61, 'benjamin.white',    'Benjamin White',    'benjamin.white@example.com'),
    (62, 'amelia.martin',     'Amelia Martin',     'amelia.martin@example.com'),
    (63, 'henry.thompson',    'Henry Thompson',    'henry.thompson@example.com'),
    (64, 'harper.clark',      'Harper Clark',      'harper.clark@example.com'),
    (65, 'alexander.lewis',   'Alexander Lewis',   'alexander.lewis@example.com'),
    (66, 'evelyn.robinson',   'Evelyn Robinson',   'evelyn.robinson@example.com'),
    (67, 'michael.hall',      'Michael Hall',      'michael.hall@example.com'),
    (68, 'abigail.allen',     'Abigail Allen',     'abigail.allen@example.com'),
    (69, 'daniel.young',      'Daniel Young',      'daniel.young@example.com'),
    (70, 'emily.king',        'Emily King',        'emily.king@example.com'),
    (71, 'matthew.wright',    'Matthew Wright',    'matthew.wright@example.com'),
    (72, 'elizabeth.scott',   'Elizabeth Scott',   'elizabeth.scott@example.com'),
    (73, 'joseph.green',      'Joseph Green',      'joseph.green@example.com'),
    (74, 'grace.baker',       'Grace Baker',       'grace.baker@example.com'),
    (75, 'andrew.adams',      'Andrew Adams',      'andrew.adams@example.com'),
    (76, 'chloe.nelson',      'Chloe Nelson',      'chloe.nelson@example.com'),
    (77, 'joshua.carter',     'Joshua Carter',     'joshua.carter@example.com'),
    (78, 'natalie.mitchell',  'Natalie Mitchell',  'natalie.mitchell@example.com'),
    (79, 'ryan.phillips',     'Ryan Phillips',     'ryan.phillips@example.com'),
    (80, 'hannah.turner',     'Hannah Turner',     'hannah.turner@example.com'),
    (81, 'nathan.parker',     'Nathan Parker',     'nathan.parker@example.com'),
    (82, 'lily.evans',        'Lily Evans',        'lily.evans@example.com'),
    (83, 'tyler.edwards',     'Tyler Edwards',     'tyler.edwards@example.com'),
    (84, 'zoey.collins',      'Zoey Collins',      'zoey.collins@example.com'),
    (85, 'brandon.stewart',   'Brandon Stewart',   'brandon.stewart@example.com'),
    (86, 'claire.morris',     'Claire Morris',     'claire.morris@example.com'),
    (87, 'justin.rogers',     'Justin Rogers',     'justin.rogers@example.com'),
    (88, 'paige.reed',        'Paige Reed',        'paige.reed@example.com'),
    (89, 'cole.bailey',       'Cole Bailey',       'cole.bailey@example.com'),
    (90, 'lauren.cooper',     'Lauren Cooper',     'lauren.cooper@example.com'),
    (91, 'dhyey.patel',       'Dhyey Patel',       'dhyey.patel@example.com');

INSERT INTO identity.users (id, username, display_name, password_hash, active, created_at, updated_at)
SELECT
    uuidv7(),
    p.handle,
    p.display_name,
    '$argon2id$v=19$m=19456,t=2,p=1$cqcAsapGAWW8xMdxW7pZyg$OTom1HqTVZ31j7M1w5qTzWOvLq05yYHDxvep47HHaOQ',
    true,
    now() - interval '40 days' - (p.n * interval '3 hours'),
    now() - interval '1 day'
FROM people p;

UPDATE people p
SET user_id = u.id
FROM identity.users u
WHERE u.username = p.handle;

INSERT INTO identity.user_identities (id, user_id, type, value_normalized, verified_at, created_at)
SELECT uuidv7(), p.user_id, 'EMAIL', p.email, now() - interval '40 days', now() - interval '40 days'
FROM people p;

-- Direct chats: dhyey.patel with people 1..80 (the first 80 names). 80 chats, all visible in his list.
INSERT INTO chat.conversations (
    id, type, title, direct_key, created_by, last_seq, last_event_seq, created_at, updated_at)
SELECT
    uuidv7(),
    'DIRECT',
    NULL,
    CASE WHEN me.user_id::text <= other.user_id::text
         THEN me.user_id::text || ':' || other.user_id::text
         ELSE other.user_id::text || ':' || me.user_id::text END,
    me.user_id,
    0,
    0,
    now() - interval '30 days',
    now() - interval '30 days'
FROM people me
JOIN people other ON other.n BETWEEN 1 AND 80
WHERE me.handle = 'dhyey.patel';

INSERT INTO chat.conversation_members (
    conversation_id, user_id, role, last_delivered_seq, last_read_seq, joined_seq, joined_at, updated_at)
SELECT c.id, split_part(c.direct_key, ':', 1)::uuid, 'MEMBER', 0, 0, 0, c.created_at, c.created_at
FROM chat.conversations c
WHERE c.type = 'DIRECT'
UNION ALL
SELECT c.id, split_part(c.direct_key, ':', 2)::uuid, 'MEMBER', 0, 0, 0, c.created_at, c.created_at
FROM chat.conversations c
WHERE c.type = 'DIRECT';

CREATE TEMP TABLE group_plan (
    n int PRIMARY KEY,
    title text NOT NULL,
    owner_n int NOT NULL,
    size int NOT NULL
);

-- 20 groups, every one includes dhyey.patel. 80 direct chats + 20 groups = 100, the list cap.
INSERT INTO group_plan (n, title, owner_n, size) VALUES
    (1,  'Weekend hike',        91, 14),
    (2,  'Sunday cricket',      6,  16),
    (3,  'Product squad',       91, 12),
    (4,  'Dinner club',         18, 12),
    (5,  'Apartment 4B',        24, 8),
    (6,  'Book club',           30, 10),
    (7,  'Road trip',           91, 10),
    (8,  'Gym buddies',         42, 12),
    (9,  'Neighbors',           48, 15),
    (10, 'Family chat',         54, 13),
    (11, 'Design crit',         60, 10),
    (12, 'Fantasy league',      66, 14),
    (13, 'Office banter',       27, 16),
    (14, 'Diwali sweets',       3,  12),
    (15, 'Movie night',         9,  9),
    (16, 'Study group',         21, 10),
    (17, 'Project Atlas',       46, 12),
    (18, 'College group',       40, 18),
    (19, 'Running club',        39, 14),
    (20, 'Board games',         64, 10);

CREATE TEMP TABLE group_row AS
SELECT g.n, uuidv7() AS id, g.title, p.user_id AS owner_id, g.owner_n, g.size
FROM group_plan g
JOIN people p ON p.n = g.owner_n;

INSERT INTO chat.conversations (
    id, type, title, direct_key, created_by, last_seq, last_event_seq, created_at, updated_at)
SELECT id, 'GROUP', title, NULL, owner_id, 0, 0, now() - interval '20 days', now() - interval '20 days'
FROM group_row;

-- Slot 0 is the owner. dhyey.patel is always a member (he is the owner when owner_n is 91).
INSERT INTO chat.conversation_members (
    conversation_id, user_id, role, last_delivered_seq, last_read_seq, joined_seq, joined_at, updated_at)
SELECT
    g.id,
    s.user_id,
    s.role,
    0, 0, 0,
    now() - interval '20 days',
    now() - interval '20 days'
FROM group_row g
JOIN LATERAL (
    SELECT picked.user_id, picked.role
    FROM (
        SELECT g.owner_id AS user_id, 'OWNER' AS role, 0 AS ord
        UNION ALL
        SELECT d.user_id, 'MEMBER', 1
        FROM people d
        WHERE d.handle = 'dhyey.patel' AND d.user_id <> g.owner_id
        UNION ALL
        SELECT p.user_id, 'MEMBER', 10 + slot.slot
        FROM generate_series(0, 40) AS slot(slot)
        JOIN people p ON p.n = 1 + ((g.owner_n + slot.slot) % 90)
        WHERE p.user_id <> g.owner_id
          AND p.handle <> 'dhyey.patel'
    ) picked
    ORDER BY picked.ord
    LIMIT g.size
) s ON true;

COMMIT;
