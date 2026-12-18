package com.messaging.chat.membership;

import com.messaging.chat.conversation.MembershipChanged;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Write-through after commit, so the cache never shows a membership that was rolled back. */
@Component
class MembershipCacheUpdater {

    private final MembershipCache cache;

    MembershipCacheUpdater(MembershipCache cache) {
        this.cache = cache;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onMembershipChanged(MembershipChanged event) {
        cache.refresh(event.conversationId());
    }
}
