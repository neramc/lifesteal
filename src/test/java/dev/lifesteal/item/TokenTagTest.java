package dev.lifesteal.item;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.support.MemoryDataContainer;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class TokenTagTest {

    private final MemoryDataContainer container = new MemoryDataContainer();

    @ParameterizedTest
    @EnumSource(TokenType.class)
    void writtenTokenIsReadBack(TokenType type) {
        ItemToken token = ItemToken.create(type);

        TokenTag.write(container, token);

        assertEquals(Optional.of(token), TokenTag.token(container));
        assertEquals(Optional.of(type), TokenTag.type(container));
    }

    @Test
    void ordinaryItemHasNoIdentity() {
        assertEquals(Optional.empty(), TokenTag.type(container));
        assertEquals(Optional.empty(), TokenTag.token(container));
    }

    @Test
    void recipePreviewIsRecognizedButCannotBeUsed() {
        TokenTag.writeType(container, TokenType.HEART);

        assertEquals(Optional.of(TokenType.HEART), TokenTag.type(container));
        assertEquals(Optional.empty(), TokenTag.token(container));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "heart", "HEART ", "DIAMOND"})
    void unknownTypeIsRejected(String type) {
        container.set(TokenTag.TYPE, PersistentDataType.STRING, type);
        container.set(
                TokenTag.TOKEN, PersistentDataType.STRING, UUID.randomUUID().toString());

        assertEquals(Optional.empty(), TokenTag.type(container));
        assertEquals(Optional.empty(), TokenTag.token(container));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid", "00000000-0000-0000-0000-00000000000g"})
    void malformedTokenIsRejected(String token) {
        TokenTag.writeType(container, TokenType.HEART);
        container.set(TokenTag.TOKEN, PersistentDataType.STRING, token);

        assertEquals(Optional.empty(), TokenTag.token(container));
    }

    @Test
    void valuesOfAnotherDataTypeAreRejected() {
        container.set(TokenTag.TYPE, PersistentDataType.INTEGER, 1);
        container.set(TokenTag.TOKEN, PersistentDataType.INTEGER, 2);

        assertEquals(Optional.empty(), TokenTag.type(container));
        assertEquals(Optional.empty(), TokenTag.token(container));
    }
}
