package dev.lifesteal.application;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenOrigin;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.Database;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 아이템 토큰의 발급과 배송 상태. 물리 아이템은 다루지 않는다. */
public final class ItemService {

    /** 한 번에 불러오는 배송 수. 플레이어 인벤토리 칸 수보다 많을 필요가 없다. */
    private static final int DELIVERY_BATCH = 36;

    private final Database database;

    public ItemService(Database database) {
        this.database = database;
    }

    public sealed interface Claim {
        record Available(List<ItemToken> tokens) implements Claim {}

        /** 탈락한 플레이어는 부활한 뒤에 수령할 수 있다. */
        record Eliminated() implements Claim {}
    }

    /** 제작대에서 이미 만들어진 아이템의 토큰을 등록한다. */
    public CompletableFuture<Void> registerCrafted(UUID operationId, ItemToken token) {
        return database.submit(work -> {
            work.history().beginOperation(operationId, "CRAFT_" + token.type());
            work.tokens().issue(token, TokenOrigin.CRAFT, operationId);
            return null;
        });
    }

    /** 관리자 지급. 대상이 오프라인이어도 배송 대기 상태로 저장된다. */
    public CompletableFuture<ItemToken> grant(UUID operationId, TokenType type, UUID recipientId) {
        ItemToken token = ItemToken.create(type);
        return database.submit(work -> {
            work.history().beginOperation(operationId, "GRANT_" + type);
            work.tokens().issue(token, TokenOrigin.ADMIN, operationId);
            work.tokens().addDelivery(token, recipientId);
            return token;
        });
    }

    public CompletableFuture<Claim> findDeliveries(UUID playerId) {
        return database.submit(work -> {
            if (work.players().find(playerId).orElseThrow().eliminated()) {
                return new Claim.Eliminated();
            }
            return new Claim.Available(work.tokens().openDeliveries(playerId, DELIVERY_BATCH));
        });
    }

    /** 아이템이 플레이어 데이터나 월드에 놓인 뒤에 호출한다. 여러 번 호출해도 결과가 같다. */
    public CompletableFuture<Void> confirmDelivered(Collection<UUID> tokenIds) {
        List<UUID> delivered = List.copyOf(tokenIds);
        return database.submit(work -> {
            work.tokens().closeDeliveries(delivered);
            return null;
        });
    }
}
