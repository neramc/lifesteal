package dev.lifesteal.messaging;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;

/** 메시지 문구를 Adventure 컴포넌트로 바꾼다. 여러 스레드에서 사용할 수 있다. */
public final class Messages {

    private static final String PREFIX = "prefix";

    private record Catalog(Component prefix, Map<Message, List<String>> templates) {}

    private volatile Catalog catalog;

    public Messages(ConfigurationSection source) {
        reload(source);
    }

    public void reload(ConfigurationSection source) {
        Map<Message, List<String>> templates = new EnumMap<>(Message.class);
        for (Message message : Message.values()) {
            List<String> lines = source.isList(message.key())
                    ? source.getStringList(message.key())
                    : List.of(source.getString(message.key(), message.key()));
            templates.put(message, List.copyOf(lines));
        }
        Component prefix = MiniMessage.miniMessage().deserialize(source.getString(PREFIX, ""));
        catalog = new Catalog(prefix, templates);
    }

    /**
     * 여러 줄이면 줄바꿈으로 이어 붙인다.
     *
     * @param values {@link Message#placeholders()} 순서의 값. 컴포넌트가 아닌 값은 태그로 해석하지 않고 글자 그대로 넣는다.
     */
    public Component render(Message message, Object... values) {
        return Component.join(JoinConfiguration.newlines(), lines(message, values));
    }

    public List<Component> lines(Message message, Object... values) {
        Catalog current = catalog;
        TagResolver placeholders = resolver(message, values, current.prefix());
        List<Component> rendered = new ArrayList<>();
        for (String template : current.templates().get(message)) {
            rendered.add(MiniMessage.miniMessage().deserialize(template, placeholders));
        }
        return rendered;
    }

    private static TagResolver resolver(Message message, Object[] values, Component prefix) {
        List<String> names = message.placeholders();
        if (names.size() != values.length) {
            throw new IllegalArgumentException(message + "에 필요한 값은 " + names + "입니다.");
        }
        TagResolver.Builder resolver = TagResolver.builder().resolver(Placeholder.component(PREFIX, prefix));
        for (int index = 0; index < values.length; index++) {
            resolver.resolver(
                    values[index] instanceof ComponentLike component
                            ? Placeholder.component(names.get(index), component)
                            : Placeholder.unparsed(names.get(index), String.valueOf(values[index])));
        }
        return resolver.build();
    }
}
