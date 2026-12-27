package dev.lifesteal.support;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.key.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataAdapterContext;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** 서버 없이 PDC 식별 규칙을 검증하기 위한 메모리 구현. 기본 타입만 지원한다. */
public final class MemoryDataContainer implements PersistentDataContainer {

    private final Map<NamespacedKey, Object> values = new HashMap<>();

    @Override
    public <P, C> void set(NamespacedKey key, PersistentDataType<P, C> type, C value) {
        values.put(key, type.toPrimitive(value, getAdapterContext()));
    }

    @Override
    public <P, C> boolean has(NamespacedKey key, PersistentDataType<P, C> type) {
        return type.getPrimitiveType().isInstance(values.get(key));
    }

    @Override
    public boolean has(NamespacedKey key) {
        return values.containsKey(key);
    }

    /** 실제 서버처럼 저장된 값의 타입이 다르면 예외를 던진다. */
    @Override
    public <P, C> C get(NamespacedKey key, PersistentDataType<P, C> type) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (!has(key, type)) {
            throw new IllegalArgumentException("저장된 타입이 다릅니다: " + key);
        }
        return type.fromPrimitive(type.getPrimitiveType().cast(value), getAdapterContext());
    }

    @Override
    public <P, C> C getOrDefault(NamespacedKey key, PersistentDataType<P, C> type, C defaultValue) {
        return has(key, type) ? get(key, type) : defaultValue;
    }

    @Override
    public void remove(NamespacedKey key) {
        values.remove(key);
    }

    @Override
    public Set<NamespacedKey> getKeys() {
        return Set.copyOf(values.keySet());
    }

    @Override
    public boolean isEmpty() {
        return values.isEmpty();
    }

    @Override
    public int getSize() {
        return values.size();
    }

    @Override
    public PersistentDataAdapterContext getAdapterContext() {
        return MemoryDataContainer::new;
    }

    @Override
    public PersistentDataType<?, ?> getPrimitiveStorageType(Key key) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void copyTo(PersistentDataContainer other, boolean replace) {
        throw new UnsupportedOperationException();
    }

    @Override
    public byte[] serializeToBytes() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void readFromBytes(byte[] bytes, boolean clear) {
        throw new UnsupportedOperationException();
    }
}
