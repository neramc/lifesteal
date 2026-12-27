package dev.lifesteal.platform;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.slf4j.Logger;

/**
 * DB 작업의 결과를 받는다. 실패를 반드시 로그로 남긴다.
 *
 * <p>콜백은 DB 스레드에서 실행되므로 {@link Scheduling}으로 다시 넘기는 일만 해야 한다.
 */
public final class Completions {

    private final Logger logger;

    public Completions(Logger logger) {
        this.logger = logger;
    }

    /** @param context 로그에서 요청을 찾을 수 있는 설명. 플레이어 UUID나 {@code operationId}를 포함한다. */
    public <T> void handle(CompletableFuture<T> future, String context, Consumer<? super T> success, Runnable failure) {
        future.whenComplete((value, exception) -> {
            try {
                if (exception == null) {
                    success.accept(value);
                } else {
                    logger.error("작업에 실패했습니다: {}", context, exception);
                    failure.run();
                }
            } catch (RuntimeException callbackFailure) {
                logger.error("작업 결과를 처리하지 못했습니다: {}", context, callbackFailure);
            }
        });
    }

    /** 결과가 필요 없는 작업. 실패만 로그로 남긴다. */
    public void logFailure(CompletableFuture<?> future, String context) {
        handle(future, context, ignored -> {}, () -> {});
    }
}
