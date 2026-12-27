package dev.lifesteal.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.application.DeathReport;
import dev.lifesteal.application.HeartService;
import dev.lifesteal.application.ItemService;
import dev.lifesteal.application.LeaderboardService;
import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.application.RevivalService;
import dev.lifesteal.application.TransferService;
import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.persistence.Database;
import dev.lifesteal.persistence.DatabaseOptions;
import dev.lifesteal.persistence.Migration;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.sqlite.SQLiteConfig;

/** 실제 SQLite 파일 위에서 서비스 전체를 구성한다. {@link #restart()}로 서버 재시작을 흉내 낸다. */
public final class TestGame implements AutoCloseable {

    public final Path file;
    public final MutableClock clock = new MutableClock();
    public volatile GameRules rules = RulesBuilder.defaults();

    public Database database;
    public HeartService hearts;
    public TransferService transfers;
    public RevivalService revivals;
    public ItemService items;
    public LeaderboardService leaderboard;

    public TestGame(Path directory) {
        this.file = directory.resolve("lifesteal.db");
        open();
    }

    private void open() {
        database = Database.open(
                file, DatabaseOptions.DEFAULT, clock, Migration.ALL, LoggerFactory.getLogger(TestGame.class));
        hearts = new HeartService(database, () -> rules);
        transfers = new TransferService(database, () -> rules);
        revivals = new RevivalService(database, () -> rules);
        items = new ItemService(database);
        leaderboard = new LeaderboardService(database);
    }

    public void restart() {
        assertTrue(database.close(Duration.ofSeconds(10)));
        open();
    }

    public PlayerIdentity join(String name) {
        PlayerIdentity player = new PlayerIdentity(UUID.nameUUIDFromBytes(name.getBytes()), name);
        await(hearts.join(player));
        return player;
    }

    public PlayerIdentity join(String name, int heartCount) {
        PlayerIdentity player = join(name);
        setHearts(player, heartCount);
        return player;
    }

    public void setHearts(PlayerIdentity player, int heartCount) {
        if (state(player).hearts() != heartCount) {
            await(hearts.adjust(UUID.randomUUID(), player.id(), HeartService.AdjustmentKind.SET, heartCount));
        }
        assertEquals(heartCount, state(player).hearts());
    }

    public PlayerState state(PlayerIdentity player) {
        return await(database.submit(work -> work.players().find(player.id()).orElseThrow()));
    }

    public TransferService.Settlement kill(PlayerIdentity victim, PlayerIdentity killer) {
        return await(transfers.settle(new DeathReport(UUID.randomUUID(), victim, killer, "PLAYER_ATTACK")));
    }

    public TransferService.Settlement die(PlayerIdentity victim) {
        return await(transfers.settle(new DeathReport(UUID.randomUUID(), victim, null, "FALL")));
    }

    /** 플레이어 하트와 사용되지 않은 하트 토큰의 합. */
    public long totalHearts() {
        return queryLong("SELECT (SELECT COALESCE(SUM(hearts), 0) FROM players)"
                + " + (SELECT COUNT(*) FROM item_tokens WHERE type = 'HEART' AND status = 'ISSUED')");
    }

    public long queryLong(String sql) {
        try (Connection connection = new SQLiteConfig().createConnection("jdbc:sqlite:" + file);
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(sql)) {
            assertTrue(row.next());
            return row.getLong(1);
        } catch (SQLException exception) {
            throw new AssertionError(sql, exception);
        }
    }

    /** 모든 테스트가 끝날 때 원장과 잔액, 외래 키, 파일 무결성을 확인한다. */
    @Override
    public void close() {
        assertTrue(database.close(Duration.ofSeconds(10)));
        assertEquals(0, queryLong("""
                SELECT COUNT(*) FROM players player
                WHERE player.hearts <> (SELECT COALESCE(SUM(delta), 0) FROM heart_transactions
                                        WHERE player_uuid = player.uuid)
                """), "원장 합계와 잔액이 일치해야 합니다.");
        assertEquals(0, queryLong("SELECT COUNT(*) FROM pragma_foreign_key_check"));
        assertEquals(1, queryLong("SELECT integrity_check = 'ok' FROM pragma_integrity_check LIMIT 1"));
    }

    public static <T> T await(CompletableFuture<T> future) {
        return future.orTimeout(20, TimeUnit.SECONDS).join();
    }
}
