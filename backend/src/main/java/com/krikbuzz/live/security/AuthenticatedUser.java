package com.krikbuzz.live.security;

public record AuthenticatedUser(
        Long id,
        String email,
        String name,
        String role
) {}
