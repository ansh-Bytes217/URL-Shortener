package com.example.shortener.service;

import org.springframework.stereotype.Component;

@Component
public class Base62Encoder {

    private static final String ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int RADIX = ALPHABET.length();

    public String encode(long value) {
        if (value < 0) {
            throw new IllegalArgumentException("Value must not be negative");
        }
        if (value == 0) {
            return "0";
        }

        StringBuilder encoded = new StringBuilder();
        while (value > 0) {
            int remainder = (int) (value % RADIX);
            encoded.append(ALPHABET.charAt(remainder));
            value /= RADIX;
        }
        return encoded.reverse().toString();
    }
}
