package dev.lifesteal.application;

import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.HeartChange;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerPair;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenOrigin;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.domain.TransferPolicy;
import dev.lifesteal.persistence.Database;
import dev.lifesteal.persistence.UnitOfWork;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** 사망 하나를 트랜잭션 하나로 정산한다. */
public final class TransferService {

    private final Database database;
    private final Supplier<GameRules> rules;

    public TransferService(Database database, Supplier<GameRules> rules) {
        this.database = database;
        this.rules = rules;
    }

    public sealed interface Settlement {
        /** 이미 처리된 사망이거나 이미 탈락한 플레이어의 사망. */
        record Ignored() implements Settlement {}

        /** 같은 쌍의 쿨다운이 남아 아무것도 바뀌지 않았다. */
        record OnCooldown(Duration remaining) implements Settlement {}

        /** @param overflow 킬러가 받지 못해 아이템이 된 하트. 킬러의 배송 대기 상태로 저장되어 있다. */
        record PlayerKill(
                PlayerState victim, PlayerState killer, TransferPolicy.Transfer transfer, List<ItemToken> overflow)
                implements Settlement {}

        record Environmental(PlayerState victim, int lost) implements Settlement {}
    }

    public CompletableFuture<Settlement> settle(DeathReport report) {
        GameRules current = rules.get();
        return database.submit(work -> {
            if (!work.history().beginOperation(report.operationId(), report.killer() == null ? "DEATH" : "KILL")) {
                return new Settlement.Ignored();
            }
            PlayerState victim = findOrRegister(work, report.victim(), current);
            if (victim.eliminated()) {
                return new Settlement.Ignored();
            }
            return report.killer() == null
                    ? settleEnvironmental(work, report, victim, current)
                    : settleKill(work, report, victim, current);
        });
    }

    private static Settlement settleEnvironmental(
            UnitOfWork work, DeathReport report, PlayerState victim, GameRules rules) throws SQLException {
        int lost = TransferPolicy.environmentalLoss(victim.hearts(), rules);
        PlayerState saved = loseHearts(work, report, victim, null, lost, HeartChange.ENVIRONMENT, rules);
        return new Settlement.Environmental(saved, lost);
    }

    private static Settlement settleKill(UnitOfWork work, DeathReport report, PlayerState victim, GameRules rules)
            throws SQLException {
        PlayerState killer = findOrRegister(work, report.killer(), rules);
        PlayerPair pair = PlayerPair.of(victim.id(), killer.id());
        Duration remaining = remainingCooldown(work, pair, rules.pairCooldown());
        if (remaining.isPositive()) {
            return new Settlement.OnCooldown(remaining);
        }
        TransferPolicy.Transfer transfer =
                TransferPolicy.resolveKill(victim.hearts(), killer.hearts(), killer.eliminated(), rules);
        PlayerState savedVictim =
                loseHearts(work, report, victim, killer.id(), transfer.victimLoss(), HeartChange.PVP_LOSS, rules);
        PlayerState savedKiller = HeartLedger.apply(
                work,
                killer,
                killer.withHearts(killer.hearts() + transfer.killerGain())
                        .withStatistics(killer.statistics().plusKill(transfer.killerGain())),
                new HeartLedger.Entry(report.operationId(), HeartChange.PVP_GAIN, victim.id(), report.cause()),
                rules);
        if (transfer.victimLoss() > 0) {
            work.cooldowns().recordTransfer(pair, work.now());
        }
        List<ItemToken> overflow = new ArrayList<>();
        if (rules.overflowBecomesItem()) {
            for (int index = 0; index < transfer.overflow(); index++) {
                ItemToken token = ItemToken.create(TokenType.HEART);
                work.tokens().issue(token, TokenOrigin.OVERFLOW, report.operationId());
                work.tokens().addDelivery(token, killer.id());
                overflow.add(token);
            }
        }
        return new Settlement.PlayerKill(savedVictim, savedKiller, transfer, List.copyOf(overflow));
    }

    private static PlayerState loseHearts(
            UnitOfWork work,
            DeathReport report,
            PlayerState victim,
            UUID killerId,
            int lost,
            HeartChange reason,
            GameRules rules)
            throws SQLException {
        PlayerState after = victim.withHearts(victim.hearts() - lost)
                .withStatistics(victim.statistics().plusDeath(lost));
        return HeartLedger.apply(
                work,
                victim,
                after,
                new HeartLedger.Entry(report.operationId(), reason, killerId, report.cause()),
                rules);
    }

    private static Duration remainingCooldown(UnitOfWork work, PlayerPair pair, Duration cooldown) throws SQLException {
        OptionalLong last = work.cooldowns().lastTransfer(pair);
        if (last.isEmpty()) {
            return Duration.ZERO;
        }
        // 시스템 시계가 뒤로 가도 남은 시간이 설정값을 넘지 않게 한다.
        long elapsed = Math.max(0, work.now() - last.getAsLong());
        Duration remaining = cooldown.minusMillis(elapsed);
        return remaining.isPositive() ? remaining : Duration.ZERO;
    }

    private static PlayerState findOrRegister(UnitOfWork work, PlayerIdentity player, GameRules rules)
            throws SQLException {
        var existing = work.players().find(player.id());
        return existing.isPresent()
                ? existing.get()
                : work.register(player.id(), player.name(), rules.hearts().starting());
    }
}
