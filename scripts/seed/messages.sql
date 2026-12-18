-- Message bodies for the chats created by seed.sql. Run in the same psql session, after seed.sql.
-- Direct chats all belong to dhyey.patel. Several are thousands of messages long so the
-- sliding window (50-message pages, 150 kept on screen) can be scrolled in both directions.
-- A trailing "(seq)" on each line makes page boundaries easy to check. Every 50th line
-- in a long thread quotes the message 180 back, which is outside the on-screen window.

\set ON_ERROR_STOP on

BEGIN;

CREATE TEMP TABLE line_bank (
    topic int NOT NULL,
    n int NOT NULL,
    body text NOT NULL,
    PRIMARY KEY (topic, n)
);

INSERT INTO line_bank (topic, n, body) VALUES
    (0, 1,  'Hey, are you free this weekend?'),
    (0, 2,  'Saturday afternoon is open. What did you have in mind?'),
    (0, 3,  'Farmers market in the morning, then a walk if the weather holds.'),
    (0, 4,  'I am in. Want to grab coffee first?'),
    (0, 5,  'Yes. The place on Oak opens at 9.'),
    (0, 6,  'Perfect. I will meet you there.'),
    (0, 7,  'Bring a tote. I always buy too much fruit.'),
    (0, 8,  'Noted. See you Saturday.'),
    (0, 9,  'Running a few minutes late, traffic on the bridge.'),
    (0, 10, 'No rush. I grabbed a table outside.'),
    (0, 11, 'Should we invite anyone else or keep it just us?'),
    (0, 12, 'Just us is nicer. We can do a bigger plan next week.'),
    (0, 13, 'Works for me. I will text when I leave.'),
    (0, 14, 'Sounds good.'),
    (0, 15, 'That was fun. Same time next week?'),
    (0, 16, 'Yes. Put it on the calendar so we do not flake.'),
    (1, 1,  'Did the staging deploy finish?'),
    (1, 2,  'Just did. Migrations looked clean.'),
    (1, 3,  'Nice. Can you smoke-test login before standup?'),
    (1, 4,  'On it. Refresh cookie path is /auth, right?'),
    (1, 5,  'Yep. Same-origin only.'),
    (1, 6,  'Login works. Logout clears the cookie too.'),
    (1, 7,  'Ship it. Thanks.'),
    (1, 8,  'Want me to watch the logs for an hour?'),
    (1, 9,  'Please. Ping me if error rate moves.'),
    (1, 10, 'Quiet so far. One slow query, not ours.'),
    (1, 11, 'Good. I will write the notes for standup.'),
    (1, 12, 'Add that delete works in direct chats but not on other people in groups.'),
    (1, 13, 'Added. Anything else for tomorrow?'),
    (1, 14, 'Just the demo. I will drive.'),
    (1, 15, 'I owe you coffee for covering the late deploy.'),
    (1, 16, 'I will collect. See you in the morning.'),
    (2, 1,  'Craving Thai tonight. You in?'),
    (2, 2,  'Always. Green curry for me.'),
    (2, 3,  'I will order from Lotus. 7:30 okay?'),
    (2, 4,  'Make it 8. Stuck in traffic.'),
    (2, 5,  '8 works. I will add spring rolls.'),
    (2, 6,  'You are the best. Heading home now.'),
    (2, 7,  'Want extra rice or are we sharing one?'),
    (2, 8,  'One is enough. I had a late lunch.'),
    (2, 9,  'Order is in. About 40 minutes.'),
    (2, 10, 'I will set the table.'),
    (2, 11, 'That curry was excellent. Save the place.'),
    (2, 12, 'Already in my favorites.'),
    (2, 13, 'Lunch tomorrow? I can do the sandwich shop.'),
    (2, 14, 'Yes. 12:30, usual table if it is free.'),
    (2, 15, 'I will get there early and grab it.'),
    (2, 16, 'See you then.'),
    (3, 1,  'Are you at the store? We are out of milk.'),
    (3, 2,  'Just walked in. What else do we need?'),
    (3, 3,  'Eggs, bread, and whatever fruit looks good.'),
    (3, 4,  'Peaches are in. I will get a few.'),
    (3, 5,  'Get oat milk too if they have it.'),
    (3, 6,  'Got it. Line is short for once.'),
    (3, 7,  'The lamp in the hall flickered again.'),
    (3, 8,  'I will swap the bulb tonight.'),
    (3, 9,  'Trash goes out tomorrow morning.'),
    (3, 10, 'I can take it on my way out.'),
    (3, 11, 'Did the plumber confirm Thursday?'),
    (3, 12, 'Yes, between 10 and 12. Someone has to be home.'),
    (3, 13, 'I will work from home that morning.'),
    (3, 14, 'Perfect. I left the spare key in the bowl.'),
    (3, 15, 'Home in 20. Need anything else?'),
    (3, 16, 'That is everything. Thank you.'),
    (4, 1,  'Are you watching the game?'),
    (4, 2,  'Just turned it on. That first over was wild.'),
    (4, 3,  'I cannot believe that catch.'),
    (4, 4,  'Want to watch the second half at my place?'),
    (4, 5,  'I can be there in 30.'),
    (4, 6,  'Bring snacks if you pass the store.'),
    (4, 7,  'On it. Any score while I was driving?'),
    (4, 8,  'They tied it. Come quick.'),
    (4, 9,  'Pickup basketball Sunday morning?'),
    (4, 10, 'I can do 9. Same court as last time?'),
    (4, 11, 'Yes. I will book it so we do not lose it.'),
    (4, 12, 'I will text the others.'),
    (4, 13, 'My knee is fine, just do not make me sprint the whole hour.'),
    (4, 14, 'We will rotate. No hero ball.'),
    (4, 15, 'Good game today. Same time next week?'),
    (4, 16, 'I am in.'),
    (5, 1,  'Did you finish the show?'),
    (5, 2,  'Last night. No spoilers, but the ending got me.'),
    (5, 3,  'Same. I sat there for a minute after the credits.'),
    (5, 4,  'Movie this Friday? The new one at the small theater.'),
    (5, 5,  'Yes. 7:15 showing if you can do that.'),
    (5, 6,  'I will get the tickets. You pick seats.'),
    (5, 7,  'Middle, not too close. I will send a screenshot.'),
    (5, 8,  'Looks good. I will meet you in the lobby.'),
    (5, 9,  'That was better than the reviews said.'),
    (5, 10, 'Agreed. The second half finally moved.'),
    (5, 11, 'We should start a list so we stop scrolling for 20 minutes.'),
    (5, 12, 'I already have three. I will share the note.'),
    (5, 13, 'Add the documentary everyone mentioned.'),
    (5, 14, 'Added. Saturday night?'),
    (5, 15, 'Saturday works. I will make popcorn this time.'),
    (5, 16, 'Deal.'),
    (6, 1,  'Did you book the train or are we driving?'),
    (6, 2,  'Driving. Leave at 7 so we miss the worst traffic.'),
    (6, 3,  'I can take the first shift.'),
    (6, 4,  'Perfect. I will pack snacks and the playlist.'),
    (6, 5,  'Hotel confirmed for two nights. Walking distance to the water.'),
    (6, 6,  'Send me the address so I save it offline.'),
    (6, 7,  'Sent. Also the parking note, it is a tight garage.'),
    (6, 8,  'We should leave a buffer for the overlook on the way back.'),
    (6, 9,  'Yes. I want that photo in daylight.'),
    (6, 10, 'I will charge the camera tonight.'),
    (6, 11, 'Weather looks clear both days.'),
    (6, 12, 'Finally. Last trip was all rain.'),
    (6, 13, 'I am packed except a jacket.'),
    (6, 14, 'Bring one. It gets cold once the sun drops.'),
    (6, 15, 'Leaving in 10. Coffee is in the cup holder.'),
    (6, 16, 'On my way down.'),
    (7, 1,  'Mom called. Sunday lunch is at their place.'),
    (7, 2,  'What time, and should I bring anything?'),
    (7, 3,  '1 o clock. Dessert would save the day.'),
    (7, 4,  'I can do a fruit tart.'),
    (7, 5,  'She will love that. Dad is grilling if it does not rain.'),
    (7, 6,  'I will come early and help set up.'),
    (7, 7,  'Can you pick up my brother on the way? His car is in the shop.'),
    (7, 8,  'Yes. Tell him 12:15 outside his building.'),
    (7, 9,  'Told him. He said thanks.'),
    (7, 10, 'How long are we staying? I have something at 6.'),
    (7, 11, 'We can leave by 4. That is plenty.'),
    (7, 12, 'Good. I will not mention the 6 o clock unless asked.'),
    (7, 13, 'Smart. You know the follow-up questions.'),
    (7, 14, 'Lunch was nice. Your tart disappeared.'),
    (7, 15, 'I noticed. I will make two next time.'),
    (7, 16, 'They already asked about next month.'),
    (8, 1,  'Did you submit the assignment?'),
    (8, 2,  'Ten minutes ago. The upload was slow.'),
    (8, 3,  'Same. I thought the site was down.'),
    (8, 4,  'Library later to study for Thursday?'),
    (8, 5,  'Yes. 6 works. I will grab a table by the windows.'),
    (8, 6,  'I will bring the notes from Monday.'),
    (8, 7,  'You are a lifesaver. I missed the first half.'),
    (8, 8,  'I figured. They are readable, I promise.'),
    (8, 9,  'Coffee after, or are you heading straight home?'),
    (8, 10, 'Coffee. I need to stay awake for the reading.'),
    (8, 11, 'The quiz was fair. Glad we reviewed those two chapters.'),
    (8, 12, 'Agreed. I blanked on one term and then it came back.'),
    (8, 13, 'Group project meeting tomorrow at noon.'),
    (8, 14, 'I can do noon. I will bring the outline.'),
    (8, 15, 'Send it tonight if you can, so we are not editing live.'),
    (8, 16, 'I will send it before 10.'),
    (9, 1,  'Did you hear that noise last night?'),
    (9, 2,  'The alarm down the hall? It stopped after a few minutes.'),
    (9, 3,  'Good. I was about to knock on doors.'),
    (9, 4,  'Package for you was left in the lobby. I moved it inside.'),
    (9, 5,  'Thank you. I will grab it after work.'),
    (9, 6,  'The elevator is out again. Stairs for a day or two.'),
    (9, 7,  'Of course it is. I will leave earlier.'),
    (9, 8,  'Building chat says the part arrives tomorrow.'),
    (9, 9,  'Are you coming to the roof thing Friday?'),
    (9, 10, 'Yes. I will bring chairs if you bring drinks.'),
    (9, 11, 'Deal. Sunset is around 7.'),
    (9, 12, 'I will come up at 6:30 to claim a corner.'),
    (9, 13, 'Someone left the garage door open this morning.'),
    (9, 14, 'I closed it. We should mention it to the manager.'),
    (9, 15, 'I will email them.'),
    (9, 16, 'Thanks. See you Friday.'),
    (10, 1, 'How is your Saturday looking?'),
    (10, 2, 'Slow, which is the point. You?'),
    (10, 3, 'Same. Want to get out of the house for an hour?'),
    (10, 4, 'Park loop, then sit somewhere with shade.'),
    (10, 5, 'I am in. 10:30 at the gate?'),
    (10, 6, '10:30. I will bring water.'),
    (10, 7, 'It is warmer than the app said. Glad we started early.'),
    (10, 8, 'Want to stop for lemonade on the way back?'),
    (10, 9, 'Yes. The stand by the playground.'),
    (10, 10, 'This was the right call. I needed the air.'),
    (10, 11, 'Next weekend is supposed to be even nicer.'),
    (10, 12, 'Then we do the longer trail. I will check the parking.'),
    (10, 13, 'If it is full we can take the bus. Less stress.'),
    (10, 14, 'Agreed. I will look at the schedule tonight.'),
    (10, 15, 'Home and horizontal. Thank you for dragging me out.'),
    (10, 16, 'Any time. Text me if you want company for groceries tomorrow.'),
    (11, 1, 'Are we still on for the holiday at your place?'),
    (11, 2, 'Yes. Come around 4, we will eat closer to 6.'),
    (11, 3, 'I can bring a side. Mashed potatoes or a salad?'),
    (11, 4, 'Salad. We already have too much starch.'),
    (11, 5, 'Done. Any nut allergies I should remember?'),
    (11, 6, 'No nuts. Everything else is fine.'),
    (11, 7, 'I will also bring the board game if people have energy after.'),
    (11, 8, 'Please. Last year we just sat there.'),
    (11, 9, 'Should I pick up ice on the way?'),
    (11, 10, 'Yes. Two bags if the store has them.'),
    (11, 11, 'Leaving now. Traffic is lighter than I expected.'),
    (11, 12, 'Door is open. We are in the kitchen.'),
    (11, 13, 'That meal was worth the prep.'),
    (11, 14, 'Leftovers are packed if you want some.'),
    (11, 15, 'I already took a box. I will return the container.'),
    (11, 16, 'No rush. Glad you came.');

CREATE TEMP TABLE reaction (
    n int PRIMARY KEY,
    body text NOT NULL
);

INSERT INTO reaction (n, body) VALUES
    (1,  'Sounds good.'),
    (2,  'On my way.'),
    (3,  'Give me 10 minutes.'),
    (4,  'Haha, fair.'),
    (5,  'Just got home.'),
    (6,  'Can we do a bit later?'),
    (7,  'Yes, that works.'),
    (8,  'I will call you after this meeting.'),
    (9,  'Send me the address.'),
    (10, 'Running late, sorry.'),
    (11, 'This made my day.'),
    (12, 'I am here.'),
    (13, 'Talk tomorrow?'),
    (14, 'Perfect.'),
    (15, 'Let me check and get back to you.'),
    (16, 'Done.');

CREATE TEMP TABLE dm AS
SELECT
    base.conv,
    base.a,
    base.b,
    base.other_name,
    base.topic,
    base.salt,
    base.gap_min,
    base.last_at,
    CASE base.other_name
        WHEN 'priya.patel' THEN 5000
        WHEN 'arjun.mehta' THEN 3000
        WHEN 'ananya.desai' THEN 2000
        WHEN 'rohan.iyer' THEN 1200
        WHEN 'kavya.reddy' THEN 800
        WHEN 'dev.rao' THEN 500
        WHEN 'aditi.sharma' THEN 500
        WHEN 'neha.gupta' THEN 250
        WHEN 'rahul.joshi' THEN 250
        WHEN 'sneha.kulkarni' THEN 160
        WHEN 'varun.menon' THEN 120
        WHEN 'ishita.banerjee' THEN 55
        WHEN 'karan.kapoor' THEN 15
        WHEN 'meera.nair' THEN 15
        ELSE 40 + ((hashtext(base.other_name) % 30) + 30) % 30
    END AS cnt,
    CASE base.other_name
        WHEN 'priya.patel' THEN 250
        WHEN 'arjun.mehta' THEN 0
        WHEN 'ananya.desai' THEN 80
        WHEN 'rohan.iyer' THEN 4
        WHEN 'kavya.reddy' THEN 200
        WHEN 'dev.rao' THEN 0
        WHEN 'aditi.sharma' THEN 150
        WHEN 'neha.gupta' THEN 40
        WHEN 'rahul.joshi' THEN 0
        WHEN 'sneha.kulkarni' THEN 0
        WHEN 'varun.menon' THEN 8
        WHEN 'ishita.banerjee' THEN 6
        WHEN 'karan.kapoor' THEN 0
        WHEN 'meera.nair' THEN 3
        ELSE ((hashtext(base.other_name || ':u') % 4) + 4) % 4
    END AS behind
FROM (
    SELECT
        c.id AS conv,
        split_part(c.direct_key, ':', 1)::uuid AS a,
        split_part(c.direct_key, ':', 2)::uuid AS b,
        CASE WHEN ua.username = 'dhyey.patel' THEN ub.username ELSE ua.username END AS other_name,
        ((hashtext(c.id::text || ':t') % 12) + 12) % 12 AS topic,
        ((hashtext(c.id::text || ':s') % 16) + 16) % 16 AS salt,
        3 AS gap_min,
        now() - CASE
            WHEN ua.username = 'priya.patel' OR ub.username = 'priya.patel' THEN interval '2 minutes'
            WHEN ua.username = 'arjun.mehta' OR ub.username = 'arjun.mehta' THEN interval '5 minutes'
            WHEN ua.username = 'ananya.desai' OR ub.username = 'ananya.desai' THEN interval '9 minutes'
            WHEN ua.username = 'kavya.reddy' OR ub.username = 'kavya.reddy' THEN interval '12 minutes'
            WHEN ua.username = 'rohan.iyer' OR ub.username = 'rohan.iyer' THEN interval '16 minutes'
            ELSE ((20 + ((hashtext(c.id::text || ':w') % 500) + 500) % 500) * interval '1 minute')
        END AS last_at
    FROM chat.conversations c
    JOIN identity.users ua ON ua.id = split_part(c.direct_key, ':', 1)::uuid
    JOIN identity.users ub ON ub.id = split_part(c.direct_key, ':', 2)::uuid
    WHERE c.type = 'DIRECT'
) base;

INSERT INTO chat.messages (
    conversation_id, id, seq, mod_seq, sender_id, client_msg_id, type, body, sent_at, version)
SELECT
    d.conv,
    uuidv7(),
    gs.seq_n,
    gs.seq_n,
    CASE WHEN gs.seq_n % 2 = 1 THEN d.a ELSE d.b END,
    uuidv7(),
    'TEXT',
    (CASE WHEN gs.seq_n % 5 = 0 THEN r.body ELSE lb.body END) || ' (' || gs.seq_n::text || ')',
    d.last_at
        - ((d.cnt - gs.seq_n) * d.gap_min) * interval '1 minute'
        - ((d.cnt - gs.seq_n) / 8) * interval '90 minutes',
    0
FROM dm d
CROSS JOIN LATERAL generate_series(1, d.cnt) AS gs(seq_n)
JOIN line_bank lb ON lb.topic = d.topic AND lb.n = 1 + ((gs.seq_n + d.salt) % 16)
JOIN reaction r ON r.n = 1 + ((gs.seq_n + d.salt) % 16);

-- Quote a message 180 back. That target sits outside the 150-message window when the chat opens at the bottom.
UPDATE chat.messages newer
SET reply_to_message_id = older.id
FROM chat.messages older
WHERE newer.conversation_id = older.conversation_id
  AND newer.type = 'TEXT'
  AND older.type = 'TEXT'
  AND newer.seq >= 240
  AND newer.seq % 50 = 0
  AND older.seq = newer.seq - 180;

UPDATE chat.conversation_members m
SET last_delivered_seq = d.cnt,
    last_read_seq = d.cnt,
    updated_at = d.last_at
FROM dm d
WHERE m.conversation_id = d.conv;

UPDATE chat.conversation_members m
SET last_read_seq = GREATEST(0, d.cnt - d.behind)
FROM dm d
JOIN identity.users me ON me.username = 'dhyey.patel'
WHERE m.conversation_id = d.conv
  AND m.user_id = me.id
  AND d.behind > 0;

CREATE TEMP TABLE grp AS
SELECT
    c.id AS conv,
    c.created_by AS owner_id,
    c.title,
    ((hashtext(c.id::text) % 100) + 100) % 100 AS bucket,
    ((hashtext(c.id::text || ':t') % 12) + 12) % 12 AS topic,
    ((hashtext(c.id::text || ':s') % 16) + 16) % 16 AS salt,
    3 + ((hashtext(c.id::text || ':g') % 6) + 6) % 6 AS gap_min,
    now() - CASE c.title
        WHEN 'Weekend hike' THEN interval '7 minutes'
        WHEN 'Sunday cricket' THEN interval '14 minutes'
        WHEN 'Product squad' THEN interval '22 minutes'
        ELSE ((30 + ((hashtext(c.id::text || ':w') % 400) + 400) % 400) * interval '1 minute')
    END AS last_at,
    CASE c.title
        WHEN 'Weekend hike' THEN 600
        WHEN 'Sunday cricket' THEN 400
        WHEN 'Product squad' THEN 250
        ELSE 60 + ((hashtext(c.id::text) % 40) + 40) % 40
    END AS text_cnt
FROM chat.conversations c
WHERE c.type = 'GROUP';

CREATE TEMP TABLE grp_member AS
SELECT
    m.conversation_id,
    m.user_id,
    (row_number() OVER (PARTITION BY m.conversation_id ORDER BY m.joined_at, m.user_id) - 1) AS slot,
    count(*) OVER (PARTITION BY m.conversation_id) AS n
FROM chat.conversation_members m
JOIN chat.conversations c ON c.id = m.conversation_id AND c.type = 'GROUP';

INSERT INTO chat.messages (
    conversation_id, id, seq, mod_seq, sender_id, client_msg_id, type, body, payload, sent_at, version)
SELECT
    g.conv,
    uuidv7(),
    1,
    1,
    g.owner_id,
    uuidv7(),
    'SYSTEM',
    NULL,
    jsonb_build_object(
        'event', 'GROUP_CREATED',
        'actorId', g.owner_id::text,
        'title', g.title,
        'userIds', COALESCE((
            SELECT jsonb_agg(gm.user_id::text ORDER BY gm.slot)
            FROM grp_member gm
            WHERE gm.conversation_id = g.conv AND gm.user_id <> g.owner_id
        ), '[]'::jsonb)
    ),
    g.last_at
        - (g.text_cnt * g.gap_min) * interval '1 minute'
        - (g.text_cnt / 8) * interval '90 minutes'
        - interval '1 minute',
    0
FROM grp g;

INSERT INTO chat.messages (
    conversation_id, id, seq, mod_seq, sender_id, client_msg_id, type, body, sent_at, version)
SELECT
    g.conv,
    uuidv7(),
    gs.seq_n + 1,
    gs.seq_n + 1,
    gm.user_id,
    uuidv7(),
    'TEXT',
    (CASE WHEN gs.seq_n % 5 = 0 THEN r.body ELSE lb.body END) || ' (' || (gs.seq_n + 1)::text || ')',
    g.last_at
        - ((g.text_cnt - gs.seq_n) * g.gap_min) * interval '1 minute'
        - ((g.text_cnt - gs.seq_n) / 8) * interval '90 minutes',
    0
FROM grp g
CROSS JOIN LATERAL generate_series(1, g.text_cnt) AS gs(seq_n)
JOIN grp_member gm
  ON gm.conversation_id = g.conv
 AND gm.slot = ((gs.seq_n + g.salt) % gm.n)
JOIN line_bank lb ON lb.topic = g.topic AND lb.n = 1 + ((gs.seq_n + g.salt) % 16)
JOIN reaction r ON r.n = 1 + ((gs.seq_n + g.salt) % 16);

UPDATE chat.conversation_members m
SET last_delivered_seq = g.text_cnt + 1,
    last_read_seq = g.text_cnt + 1,
    updated_at = g.last_at
FROM grp g
WHERE m.conversation_id = g.conv
  AND m.user_id = g.owner_id;

UPDATE chat.conversation_members m
SET last_delivered_seq = g.text_cnt + 1,
    last_read_seq = GREATEST(1, g.text_cnt + 1 - (1 + (g.bucket % 5))),
    updated_at = g.last_at
FROM grp g
WHERE m.conversation_id = g.conv
  AND m.user_id <> g.owner_id;

-- dhyey.patel: Weekend hike opens on a divider with history both ways; Sunday cricket is a shorter jump.
UPDATE chat.conversation_members m
SET last_delivered_seq = g.text_cnt + 1,
    last_read_seq = CASE g.title
        WHEN 'Weekend hike' THEN GREATEST(1, g.text_cnt + 1 - 120)
        WHEN 'Sunday cricket' THEN GREATEST(1, g.text_cnt + 1 - 30)
        WHEN 'Product squad' THEN GREATEST(1, g.text_cnt + 1 - 8)
        ELSE g.text_cnt + 1
    END,
    updated_at = g.last_at
FROM grp g
JOIN identity.users me ON me.username = 'dhyey.patel'
WHERE m.conversation_id = g.conv
  AND m.user_id = me.id;

UPDATE chat.conversations c
SET last_seq = x.seq,
    last_event_seq = x.mod_seq,
    last_message_id = x.id,
    last_message_at = x.sent_at,
    last_sender_id = x.sender_id,
    updated_at = x.sent_at
FROM (
    SELECT DISTINCT ON (conversation_id)
        conversation_id, id, seq, mod_seq, sent_at, sender_id
    FROM chat.messages
    ORDER BY conversation_id, seq DESC
) x
WHERE c.id = x.conversation_id;

UPDATE chat.conversations c
SET created_at = x.first_at - interval '10 minutes'
FROM (
    SELECT conversation_id, min(sent_at) AS first_at
    FROM chat.messages
    GROUP BY conversation_id
) x
WHERE c.id = x.conversation_id;

UPDATE chat.conversation_members m
SET joined_at = c.created_at
FROM chat.conversations c
WHERE m.conversation_id = c.id;

COMMIT;

SELECT
    (SELECT count(*) FROM identity.users) AS users,
    (SELECT count(*) FROM chat.conversations WHERE type = 'DIRECT') AS direct_chats,
    (SELECT count(*) FROM chat.conversations WHERE type = 'GROUP') AS groups,
    (SELECT count(*) FROM chat.messages) AS messages,
    (SELECT count(*) FROM chat.conversation_members m
        JOIN identity.users u ON u.id = m.user_id
        WHERE u.username = 'dhyey.patel') AS dhyey_chats,
    (SELECT coalesce(max(d.cnt), 0) FROM dm d WHERE d.other_name = 'priya.patel') AS priya_messages;
