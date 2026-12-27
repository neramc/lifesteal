package dev.lifesteal.domain;

/** 토큰이 만들어진 경로. 감사 기록에 남는다. */
public enum TokenOrigin {
    WITHDRAWAL,
    OVERFLOW,
    CRAFT,
    ADMIN
}
