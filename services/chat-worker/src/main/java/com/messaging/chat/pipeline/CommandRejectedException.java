package com.messaging.chat.pipeline;

/** Thrown inside the processing transaction to roll it back; the listener turns it into an error frame. */
class CommandRejectedException extends RuntimeException {

    private final Rejection rejection;

    CommandRejectedException(Rejection rejection, String message) {
        super(message, null, false, false);
        this.rejection = rejection;
    }

    Rejection rejection() {
        return rejection;
    }
}
