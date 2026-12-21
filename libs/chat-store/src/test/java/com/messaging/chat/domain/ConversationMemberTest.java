package com.messaging.chat.domain;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConversationMemberTest {

    @Test
    void historyStartsAfterJoinAndIncludesTheLeaveEvent() {
        var member = new ConversationMember(UUID.randomUUID(), UUID.randomUUID(), MemberRole.MEMBER, 10, Instant.EPOCH);
        assertFalse(member.canSee(10));
        assertTrue(member.canSee(11));

        member.leave(15, Instant.EPOCH.plusSeconds(5));
        assertFalse(member.isActive());
        assertTrue(member.canSee(15));
        assertFalse(member.canSee(16));

        member.rejoin(20, MemberRole.ADMIN, Instant.EPOCH.plusSeconds(10));
        assertTrue(member.isActive());
        assertFalse(member.canSee(15));
        assertFalse(member.canSee(20));
        assertTrue(member.canSee(21));
    }
}
