package dev.lifesteal.application;

import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.persistence.Database;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** 상위 순위 캐시. 요청이 있을 때만 조회하고, 플레이어 상태가 커밋되면 버린다. */
public final class LeaderboardService {

    public static final int SIZE = 10;

    private final Database database;
    private final AtomicReference<CompletableFuture<List<PlayerState>>> cache = new AtomicReference<>();

    public LeaderboardService(Database database) {
        this.database = database;
        database.onCommit(changed -> cache.set(null));
    }

    public CompletableFuture<List<PlayerState>> top() {
        CompletableFuture<List<PlayerState>> cached = cache.get();
        if (cached != null) {
            return cached;
        }
        // 조회를 제출하기 전에 캐시에 먼저 넣는다. 그래야 조회 직후의 커밋이 이 결과를 확실히 무효화한다.
        CompletableFuture<List<PlayerState>> loading = new CompletableFuture<>();
        if (!cache.compareAndSet(null, loading)) {
            return top();
        }
        database.submit(work -> work.players().findTop(SIZE)).whenComplete((top, failure) -> {
            if (failure == null) {
                loading.complete(top);
            } else {
                cache.compareAndSet(loading, null);
                loading.completeExceptionally(failure);
            }
        });
        return loading;
    }
}
