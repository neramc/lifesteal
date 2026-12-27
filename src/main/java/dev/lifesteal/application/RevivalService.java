package dev.lifesteal.application;

import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.HeartChange;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.Database;
import dev.lifesteal.persistence.TokenRepository;
import dev.lifesteal.persistence.UnitOfWork;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** 탈락한 플레이어의 부활. 대상이 오프라인이면 {@code revivalPending} 상태로 남아 다음 접속 때 적용된다. */
public final class RevivalService {

    /** 부활 목록과 자동 완성에 보여 줄 최대 인원. */
    private static final int LISTING_LIMIT = 50;

    private final Database database;
    private final Supplier<GameRules> rules;

    public RevivalService(Database database, Supplier<GameRules> rules) {
        this.database = database;
        this.rules = rules;
    }

    public sealed interface Revival {
        record Completed(PlayerState target) implements Revival {}

        record UnknownTarget() implements Revival {}

        record NotEliminated(PlayerState target) implements Revival {}

        record ActorEliminated() implements Revival {}

        record InvalidToken(TokenRepository.Status status) implements Revival {}

        record Disabled() implements Revival {}

        record Duplicate() implements Revival {}
    }

    /** 부활 신호기를 소모해 부활시킨다. 토큰 사용과 부활은 함께 커밋되거나 함께 취소된다. */
    public CompletableFuture<Revival> reviveWithBeacon(
            UUID operationId, UUID actorId, String targetName, UUID tokenId) {
        GameRules current = rules.get();
        if (!current.revivalEnabled() || !current.reviveBeaconEnabled()) {
            return CompletableFuture.completedFuture(new Revival.Disabled());
        }
        ItemToken token = new ItemToken(tokenId, TokenType.REVIVE_BEACON);
        return database.submit(work -> {
            if (work.players().find(actorId).orElseThrow().eliminated()) {
                return new Revival.ActorEliminated();
            }
            TokenRepository.Status status = work.tokens().status(token);
            if (status != TokenRepository.Status.ISSUED) {
                return new Revival.InvalidToken(status);
            }
            return revive(work, operationId, actorId, targetName, token, current);
        });
    }

    /** @param actorId 콘솔에서 실행하면 {@code null} */
    public CompletableFuture<Revival> reviveAsAdministrator(UUID operationId, UUID actorId, String targetName) {
        GameRules current = rules.get();
        return database.submit(work -> revive(work, operationId, actorId, targetName, null, current));
    }

    /** 온라인 플레이어에게 부활을 적용한 뒤 호출한다. 그사이 다시 탈락했다면 아무것도 바꾸지 않는다. */
    public CompletableFuture<Void> confirmApplied(UUID targetId) {
        return database.submit(work -> {
            Optional<PlayerState> state = work.players().find(targetId).filter(PlayerState::revivalPending);
            if (state.isPresent()) {
                work.save(state.get().revivalApplied());
                work.history().markRevivalsApplied(targetId);
            }
            return null;
        });
    }

    public CompletableFuture<List<PlayerState>> eliminatedPlayers() {
        return database.submit(work -> work.players().findEliminated(LISTING_LIMIT));
    }

    private static Revival revive(
            UnitOfWork work, UUID operationId, UUID actorId, String targetName, ItemToken token, GameRules rules)
            throws SQLException {
        Optional<PlayerState> found = work.players().findByName(targetName);
        if (found.isEmpty()) {
            return new Revival.UnknownTarget();
        }
        PlayerState before = found.get();
        if (!before.eliminated()) {
            return new Revival.NotEliminated(before);
        }
        if (!work.history().beginOperation(operationId, HeartChange.REVIVAL.name())) {
            return new Revival.Duplicate();
        }
        if (token != null) {
            work.tokens().redeem(token, actorId, operationId);
        }
        PlayerState saved = HeartLedger.apply(
                work,
                before,
                before.revive(rules.revivalHearts()),
                new HeartLedger.Entry(operationId, HeartChange.REVIVAL, actorId, "REVIVAL"),
                rules);
        work.history()
                .recordRevival(operationId, saved.id(), actorId, token == null ? null : token.id(), saved.hearts());
        return new Revival.Completed(saved);
    }
}
