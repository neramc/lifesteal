package dev.lifesteal.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.domain.CombatRules;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class CombatServiceTest {

    private final AtomicLong nanos = new AtomicLong(Long.MAX_VALUE - 1_000);
    private CombatRules rules = new CombatRules(true, Duration.ofSeconds(15), true, Duration.ofSeconds(5));
    private final CombatService combat = new CombatService(() -> rules, nanos::get);
    private final PlayerSession alex = session("Alex");
    private final PlayerSession steve = session("Steve");
    private final PlayerSession sunny = session("Sunny");

    private static PlayerSession session(String name) {
        return new PlayerSession(new PlayerIdentity(UUID.nameUUIDFromBytes(name.getBytes()), name));
    }

    private void advance(Duration duration) {
        nanos.addAndGet(duration.toNanos());
    }

    @Test
    void bothSidesEnterCombatAndOnlyOnce() {
        assertEquals(new CombatService.Tagged(true, true), combat.recordHit(alex, steve));
        assertEquals(new CombatService.Tagged(false, false), combat.recordHit(alex, steve));
        assertEquals(Optional.of(steve.player()), combat.logoutOpponent(alex));
        assertEquals(Optional.of(alex.player()), combat.logoutOpponent(steve));
    }

    @Test
    void combatExpiresExactlyAtTheConfiguredTimeAcrossClockOverflow() {
        combat.recordHit(alex, steve);
        advance(Duration.ofSeconds(15).minusNanos(1));
        assertTrue(combat.opponent(alex).isPresent());
        advance(Duration.ofNanos(1));
        assertEquals(Optional.empty(), combat.opponent(alex));
        assertEquals(Optional.empty(), combat.logoutOpponent(steve));
    }

    @Test
    void newDamageRefreshesExpiration() {
        combat.recordHit(alex, steve);
        advance(Duration.ofSeconds(10));
        combat.recordHit(alex, steve);
        advance(Duration.ofSeconds(10));
        assertTrue(combat.opponent(alex).isPresent());
    }

    @Test
    void attackerOfThePlayerIsPreferredOverOwnTarget() {
        combat.recordHit(alex, steve);
        combat.recordHit(sunny, alex);
        assertEquals(Optional.of(steve.player()), combat.opponent(alex));
        advance(Duration.ofSeconds(14));
        combat.recordHit(sunny, alex);
        advance(Duration.ofSeconds(2));
        assertEquals(Optional.of(sunny.player()), combat.opponent(alex));
    }

    @Test
    void killCreditGoesOnlyToRecentAttacker() {
        combat.recordHit(alex, steve);
        assertEquals(Optional.of(steve.player()), combat.killCredit(alex));
        assertEquals(Optional.empty(), combat.killCredit(steve));
        advance(Duration.ofSeconds(5));
        assertEquals(Optional.empty(), combat.killCredit(alex));
        assertTrue(combat.opponent(alex).isPresent());
    }

    @Test
    void disabledCombatStillTracksKillCredit() {
        rules = new CombatRules(false, Duration.ofSeconds(15), true, Duration.ofSeconds(5));
        assertEquals(new CombatService.Tagged(false, false), combat.recordHit(alex, steve));
        assertEquals(Optional.empty(), combat.logoutOpponent(alex));
        assertEquals(Optional.of(steve.player()), combat.killCredit(alex));
    }

    @Test
    void logoutPenaltyCanBeDisabledSeparately() {
        rules = new CombatRules(true, Duration.ofSeconds(15), false, Duration.ofSeconds(5));
        combat.recordHit(alex, steve);
        assertTrue(combat.opponent(alex).isPresent());
        assertEquals(Optional.empty(), combat.logoutOpponent(alex));
    }

    @Test
    void clearedCombatIsNotPunished() {
        combat.recordHit(alex, steve);
        combat.clear(alex);
        assertEquals(Optional.empty(), combat.logoutOpponent(alex));
        assertEquals(Optional.empty(), combat.killCredit(alex));
    }

    @Test
    void winnerIsReleasedOnlyFromTheDefeatedOpponent() {
        combat.recordHit(alex, steve);
        combat.release(steve, alex.player());
        assertEquals(Optional.empty(), combat.logoutOpponent(steve));

        combat.recordHit(alex, steve);
        combat.recordHit(steve, sunny);
        combat.release(steve, alex.player());
        assertEquals(Optional.of(sunny.player()), combat.logoutOpponent(steve));
    }
}
