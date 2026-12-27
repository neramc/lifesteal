package dev.lifesteal.config;

/** 부활 위치. {@code useWorldSpawn}이면 나머지 값은 쓰지 않는다. */
public record SpawnSettings(
        boolean useWorldSpawn, String world, double x, double y, double z, float yaw, float pitch) {}
