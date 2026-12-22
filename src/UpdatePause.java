package com.musicupdater.app;

// The upstream network scheduler is not installed in this offline application.
final class UpdatePause {
    static void await(java.util.function.BooleanSupplier cancelled) {
        throw new UnsupportedOperationException("אין תמיכה בהורדות");
    }
}
