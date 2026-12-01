package com.manhnv.capstonebakerai.identity.service;

import java.nio.charset.StandardCharsets;
final class BcryptPasswordLimit {

    static final int MAX_BYTES = 72;

    private BcryptPasswordLimit() {
    }

    static boolean exceeds(String rawPassword) {
        return rawPassword != null && rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }
}
