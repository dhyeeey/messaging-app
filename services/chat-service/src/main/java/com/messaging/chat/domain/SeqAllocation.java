package com.messaging.chat.domain;

/** Result of allocating the next message position: {@code seq} for the message, {@code eventSeq} as its mod_seq. */
public interface SeqAllocation {

    long getSeq();

    long getEventSeq();
}
