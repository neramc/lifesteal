package dev.lifesteal.application;

import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.HeartChange;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenOrigin;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.Database;
import dev.lifesteal.persistence.TokenRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** 플레이어 등록, 조회, 하트 인출과 사용, 관리자 조정. */
public final class HeartService {

    private final Database database;
    private final Supplier<GameRules> rules;

    public HeartService(Database database, Supplier<GameRules> rules) {
        this.database = database;
        this.rules = rules;
    }

    public sealed interface Withdrawal {
        record Completed(PlayerState state, List<ItemToken> tokens) implements Withdrawal {}

        /** @param withdrawable 지금 인출할 수 있는 최대 개수 */
        record Insufficient(int hearts, int withdrawable) implements Withdrawal {}

        record Eliminated() implements Withdrawal {}

        record Disabled() implements Withdrawal {}

        record Duplicate() implements Withdrawal {}
    }

    public sealed interface Redemption {
        record Completed(PlayerState state) implements Redemption {}

        record AtMaximum(int maximum) implements Redemption {}

        record Eliminated() implements Redemption {}

        record Disabled() implements Redemption {}

        /** 등록되지 않았거나 이미 사용된 토큰. */
        record InvalidToken(TokenRepository.Status status) implements Redemption {}
    }

    public enum AdjustmentKind {
        SET(HeartChange.ADMIN_SET),
        GIVE(HeartChange.ADMIN_GIVE),
        TAKE(HeartChange.ADMIN_TAKE);

        private final HeartChange reason;

        AdjustmentKind(HeartChange reason) {
            this.reason = reason;
        }

        private long resultFrom(long hearts, int amount) {
            return switch (this) {
                case SET -> amount;
                case GIVE -> hearts + amount;
                case TAKE -> hearts - amount;
            };
        }
    }

    public sealed interface Adjustment {
        record Completed(PlayerState before, PlayerState after) implements Adjustment {}

        record OutOfRange(int hearts, int minimum, int maximum) implements Adjustment {}

        record Eliminated(PlayerState state) implements Adjustment {}

        record Duplicate() implements Adjustment {}
    }

    /** 접속한 플레이어를 등록하거나 불러온다. 최대 하트 설정이 낮아졌다면 이때 맞춘다. */
    public CompletableFuture<PlayerState> join(PlayerIdentity player) {
        GameRules current = rules.get();
        return database.submit(work -> {
            Optional<PlayerState> existing = work.players().find(player.id());
            if (existing.isEmpty()) {
                return work.register(
                        player.id(), player.name(), current.hearts().starting());
            }
            work.players().recordSeen(player.id(), player.name());
            PlayerState state = existing.get().withName(player.name());
            int maximum = current.hearts().maximum();
            if (state.hearts() <= maximum) {
                return state;
            }
            UUID operationId = UUID.randomUUID();
            work.history().beginOperation(operationId, HeartChange.LIMIT_ADJUSTMENT.name());
            return HeartLedger.apply(
                    work,
                    state,
                    state.withHearts(maximum),
                    new HeartLedger.Entry(operationId, HeartChange.LIMIT_ADJUSTMENT, null, "LIMIT_ADJUSTMENT"),
                    current);
        });
    }

    public CompletableFuture<Optional<PlayerState>> findByName(String name) {
        return database.submit(work -> work.players().findByName(name));
    }

    /** 하트를 같은 수의 아이템 토큰으로 바꾼다. 토큰은 수령이 확인될 때까지 배송 대기 상태로 남는다. */
    public CompletableFuture<Withdrawal> withdraw(UUID operationId, UUID playerId, int amount) {
        if (amount < 1) {
            throw new IllegalArgumentException("인출량은 1 이상이어야 합니다: " + amount);
        }
        GameRules current = rules.get();
        if (!current.heartItemEnabled()) {
            return CompletableFuture.completedFuture(new Withdrawal.Disabled());
        }
        return database.submit(work -> {
            PlayerState before = work.players().find(playerId).orElseThrow();
            if (before.eliminated()) {
                return new Withdrawal.Eliminated();
            }
            int reserve = Math.max(current.minimumHeartsAfterWithdrawal(), current.floor());
            int withdrawable = Math.max(0, before.hearts() - reserve);
            if (amount > withdrawable) {
                return new Withdrawal.Insufficient(before.hearts(), withdrawable);
            }
            if (!work.history().beginOperation(operationId, HeartChange.WITHDRAWAL.name())) {
                return new Withdrawal.Duplicate();
            }
            PlayerState after = before.withHearts(before.hearts() - amount)
                    .withStatistics(before.statistics().plusWithdrawals(amount));
            PlayerState saved = HeartLedger.apply(
                    work,
                    before,
                    after,
                    new HeartLedger.Entry(operationId, HeartChange.WITHDRAWAL, null, "WITHDRAWAL"),
                    current);
            List<ItemToken> tokens = new ArrayList<>(amount);
            for (int index = 0; index < amount; index++) {
                ItemToken token = ItemToken.create(TokenType.HEART);
                work.tokens().issue(token, TokenOrigin.WITHDRAWAL, operationId);
                work.tokens().addDelivery(token, playerId);
                tokens.add(token);
            }
            return new Withdrawal.Completed(saved, List.copyOf(tokens));
        });
    }

    /** 하트 토큰 하나를 하트 1개로 바꾼다. 같은 토큰은 어떤 순서로 요청해도 한 번만 성공한다. */
    public CompletableFuture<Redemption> redeem(UUID operationId, UUID playerId, UUID tokenId) {
        GameRules current = rules.get();
        if (!current.heartItemEnabled()) {
            return CompletableFuture.completedFuture(new Redemption.Disabled());
        }
        ItemToken token = new ItemToken(tokenId, TokenType.HEART);
        return database.submit(work -> {
            TokenRepository.Status status = work.tokens().status(token);
            if (status != TokenRepository.Status.ISSUED) {
                return new Redemption.InvalidToken(status);
            }
            PlayerState before = work.players().find(playerId).orElseThrow();
            if (before.eliminated()) {
                return new Redemption.Eliminated();
            }
            int maximum = current.hearts().maximum();
            if (before.hearts() >= maximum) {
                return new Redemption.AtMaximum(maximum);
            }
            work.history().beginOperation(operationId, HeartChange.REDEMPTION.name());
            work.tokens().redeem(token, playerId, operationId);
            PlayerState saved = HeartLedger.apply(
                    work,
                    before,
                    before.withHearts(before.hearts() + 1),
                    new HeartLedger.Entry(operationId, HeartChange.REDEMPTION, null, "REDEMPTION"),
                    current);
            return new Redemption.Completed(saved);
        });
    }

    /** 관리자 조정. 범위를 벗어나면 일부만 반영하지 않고 거부한다. */
    public CompletableFuture<Adjustment> adjust(UUID operationId, UUID targetId, AdjustmentKind kind, int amount) {
        GameRules current = rules.get();
        return database.submit(work -> {
            PlayerState before = work.players().find(targetId).orElseThrow();
            if (before.eliminated()) {
                return new Adjustment.Eliminated(before);
            }
            long requested = kind.resultFrom(before.hearts(), amount);
            int maximum = current.hearts().maximum();
            if (amount < 0 || requested < current.floor() || requested > maximum) {
                return new Adjustment.OutOfRange(before.hearts(), current.floor(), maximum);
            }
            if (!work.history().beginOperation(operationId, kind.reason.name())) {
                return new Adjustment.Duplicate();
            }
            PlayerState saved = HeartLedger.apply(
                    work,
                    before,
                    before.withHearts((int) requested),
                    new HeartLedger.Entry(operationId, kind.reason, null, kind.reason.name()),
                    current);
            return new Adjustment.Completed(before, saved);
        });
    }
}
