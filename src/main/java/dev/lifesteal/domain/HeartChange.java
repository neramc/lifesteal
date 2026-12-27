package dev.lifesteal.domain;

/** 하트가 바뀐 이유. {@code heart_transactions.reason}에 이름 그대로 저장된다. */
public enum HeartChange {
    INITIAL,
    PVP_LOSS,
    PVP_GAIN,
    ENVIRONMENT,
    WITHDRAWAL,
    REDEMPTION,
    REVIVAL,
    ADMIN_SET,
    ADMIN_GIVE,
    ADMIN_TAKE,
    LIMIT_ADJUSTMENT
}
