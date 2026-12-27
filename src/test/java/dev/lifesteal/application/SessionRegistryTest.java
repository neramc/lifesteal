package dev.lifesteal.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.domain.PlayerState;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SessionRegistryTest {

    private final PlayerIdentity alex = new PlayerIdentity(new UUID(1, 1), "Alex");
    private final SessionRegistry sessions = new SessionRegistry();

    @Test
    void olderSnapshotNeverReplacesNewerOne() {
        PlayerSession session = sessions.open(alex);
        PlayerState state = PlayerState.fresh(alex.id(), "Alex", 10);
        sessions.publish(state.withHearts(8).withVersion(3));
        sessions.publish(state.withHearts(9).withVersion(2));
        assertEquals(8, session.state().orElseThrow().hearts());
    }

    @Test
    void lateCommitDoesNotRecreateClosedSession() {
        PlayerSession session = sessions.open(alex);
        sessions.close(session);
        sessions.publish(PlayerState.fresh(alex.id(), "Alex", 10).withVersion(1));
        assertTrue(sessions.find(alex.id()).isEmpty());
        assertTrue(sessions.all().isEmpty());
    }

    @Test
    void closingOldSessionKeepsReconnectedSession() {
        PlayerSession old = sessions.open(alex);
        PlayerSession reconnected = sessions.open(alex);
        sessions.close(old);
        assertSame(reconnected, sessions.find(alex.id()).orElseThrow());
    }

    @Test
    void deathIsHandledOncePerLife() {
        PlayerSession session = sessions.open(alex);
        assertTrue(session.beginDeath());
        assertFalse(session.beginDeath());
        session.markAlive();
        assertTrue(session.beginDeath());
    }

    @Test
    void sameTokenCannotBeUsedTwiceAtOnce() {
        PlayerSession session = sessions.open(alex);
        UUID token = UUID.randomUUID();
        assertTrue(session.beginUse(token));
        assertFalse(session.beginUse(token));
        session.endUse(token);
        assertTrue(session.beginUse(token));
    }

    @Test
    void itemOfATokenIsCreatedOncePerSession() {
        PlayerSession session = sessions.open(alex);
        UUID token = UUID.randomUUID();
        assertTrue(session.beginDelivery(token));
        assertFalse(session.beginDelivery(token));
        assertTrue(session.beginDelivery(UUID.randomUUID()));
    }

    @Test
    void revivalIsAppliedOnceUntilItIsConfirmed() {
        PlayerSession session = sessions.open(alex);
        assertTrue(session.beginRevival());
        assertFalse(session.beginRevival());
        session.endRevival();
        assertTrue(session.beginRevival());
    }
}
