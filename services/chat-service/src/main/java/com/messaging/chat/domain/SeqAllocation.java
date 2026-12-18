package com.messaging.chat.domain;

/** Result of allocating the next message position: {@code seq} for the message, {@code eventSeq} as its mod_seq. */
public record SeqAllocation(long seq, long eventSeq) {
}
