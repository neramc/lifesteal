package dev.lifesteal.application;

import dev.lifesteal.domain.ItemToken;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 배송 대기 토큰을 인벤토리에 어떻게 넣을지에 대한 결정.
 *
 * @param create 새로 만들어 빈칸에 넣을 아이템
 * @param settled 배송이 끝난 토큰. 새로 만들 것과 이미 받은 것을 모두 포함한다.
 * @param remaining 자리가 없어 대기 상태로 남길 개수
 */
public record DeliveryPlan(List<ItemToken> create, List<UUID> settled, int remaining) {

    /**
     * @param carried 이미 인벤토리에 있는 토큰. 배송 완료를 기록하기 전에 서버가 멈췄다면 생길 수 있다.
     * @param beginDelivery 토큰의 물리 아이템을 만들 권리를 얻는다. 이미 만들었다면 {@code false}다.
     */
    public static DeliveryPlan of(
            List<ItemToken> tokens, Set<UUID> carried, int freeSlots, Predicate<UUID> beginDelivery) {
        List<ItemToken> create = new ArrayList<>();
        List<UUID> settled = new ArrayList<>();
        for (ItemToken token : tokens) {
            if (!carried.contains(token.id())) {
                if (create.size() >= freeSlots) {
                    continue;
                }
                if (beginDelivery.test(token.id())) {
                    create.add(token);
                }
            }
            settled.add(token.id());
        }
        return new DeliveryPlan(List.copyOf(create), List.copyOf(settled), tokens.size() - settled.size());
    }
}
