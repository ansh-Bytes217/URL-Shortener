package com.example.shortener.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Base62EncoderTest {

    private final Base62Encoder encoder = new Base62Encoder();

    @Test
    void encodesBase62Boundaries() {
        assertEquals("0", encoder.encode(0));
        assertEquals("Z", encoder.encode(61));
        assertEquals("10", encoder.encode(62));
        assertEquals("ZZ", encoder.encode(3843));
    }

    @Test
    void rejectsNegativeValues() {
        assertThrows(IllegalArgumentException.class, () -> encoder.encode(-1));
    }
}
