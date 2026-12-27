package dev.lifesteal.messaging;

import java.util.List;

/** 플레이어에게 보여 주는 모든 메시지. 문구는 {@code messages_ko.yml}에 있다. */
public enum Message {
    ERROR("general.error"),
    LOADING("general.loading"),
    LOAD_FAILED("general.load-failed"),
    PLAYER_ONLY("general.player-only"),
    UNKNOWN_PLAYER("general.unknown-player", "player"),
    ELIMINATED("general.eliminated"),

    HEARTS_SELF("hearts.self", "hearts", "maximum"),
    HEARTS_OTHER("hearts.other", "player", "hearts", "maximum"),
    HEARTS_OTHER_ELIMINATED("hearts.other-eliminated", "player"),
    HEARTS_ACTION_BAR("hearts.action-bar", "hearts", "maximum"),

    DEATH_VICTIM("death.victim", "killer", "lost", "hearts"),
    DEATH_KILLER("death.killer", "victim", "gained", "hearts"),
    DEATH_OVERFLOW_DROPPED("death.killer-overflow-dropped", "amount"),
    DEATH_OVERFLOW_PENDING("death.killer-overflow-pending", "amount"),
    DEATH_OVERFLOW_DISCARDED("death.killer-overflow-discarded"),
    DEATH_NOTHING_TO_TAKE("death.nothing-to-take", "victim"),
    DEATH_COOLDOWN_KILLER("death.cooldown-killer", "victim", "remaining"),
    DEATH_COOLDOWN_VICTIM("death.cooldown-victim", "killer"),
    DEATH_ENVIRONMENT("death.environment", "lost", "hearts"),

    ELIMINATION_ANNOUNCEMENT("elimination.announcement", "player"),
    ELIMINATION_SELF("elimination.self"),

    COMBAT_TAGGED("combat.tagged", "seconds"),
    COMBAT_LOGOUT("combat.logout", "player", "opponent"),

    WITHDRAW_USAGE("withdraw.usage"),
    WITHDRAW_SUCCESS("withdraw.success", "amount", "hearts"),
    WITHDRAW_INSUFFICIENT("withdraw.insufficient", "withdrawable"),
    WITHDRAW_DISABLED("withdraw.disabled"),

    REDEEM_SUCCESS("redeem.success", "hearts"),
    REDEEM_AT_MAXIMUM("redeem.at-maximum", "maximum"),
    REDEEM_ALREADY_USED("redeem.already-used"),
    REDEEM_UNKNOWN_ITEM("redeem.unknown-item"),

    CLAIM_NOTHING("claim.nothing"),
    CLAIM_RECEIVED("claim.received", "amount"),
    CLAIM_INVENTORY_FULL("claim.inventory-full", "amount"),
    CLAIM_AVAILABLE("claim.available", "amount"),

    HEART_NAME("items.heart.name"),
    HEART_LORE("items.heart.lore"),
    REVIVE_BEACON_NAME("items.revive-beacon.name"),
    REVIVE_BEACON_LORE("items.revive-beacon.lore"),

    CRAFT_ONE_AT_A_TIME("craft.one-at-a-time"),
    CRAFT_NOT_REGISTERED("craft.not-registered"),

    REVIVE_NO_BEACON("revive.no-beacon"),
    REVIVE_LIST_HEADER("revive.list-header"),
    REVIVE_LIST_ENTRY("revive.list-entry", "player"),
    REVIVE_LIST_EMPTY("revive.list-empty"),
    REVIVE_NOT_ELIMINATED("revive.not-eliminated", "player"),
    REVIVE_ANNOUNCEMENT("revive.announcement", "actor", "player"),
    REVIVE_ANNOUNCEMENT_ADMIN("revive.announcement-admin", "player"),
    REVIVE_SUCCESS("revive.success", "player"),
    REVIVE_SELF("revive.self", "hearts"),
    REVIVE_DISABLED("revive.disabled"),

    STATS("stats", "player", "hearts", "kills", "deaths", "gained", "lost", "withdrawals", "revivals", "eliminations"),

    TOP_HEADER("top.header"),
    TOP_ENTRY("top.entry", "rank", "player", "hearts", "kills"),
    TOP_EMPTY("top.empty"),

    RECIPE_HEADER("recipe.header", "item"),
    RECIPE_ROW("recipe.row", "left", "center", "right"),
    RECIPE_EMPTY_SLOT("recipe.empty-slot"),
    RECIPE_NONE("recipe.none"),

    ADMIN_ADJUSTED("admin.adjusted", "player", "before", "after"),
    ADMIN_OUT_OF_RANGE("admin.out-of-range", "minimum", "maximum", "hearts"),
    ADMIN_TARGET_ELIMINATED("admin.target-eliminated", "player"),
    ADMIN_ITEM_DELIVERED("admin.item-delivered", "player", "item"),
    ADMIN_ITEM_PENDING("admin.item-pending", "player", "item"),

    RELOAD_SUCCESS("reload.success"),
    RELOAD_RESTART_REQUIRED("reload.restart-required"),
    RELOAD_REJECTED("reload.rejected"),
    RELOAD_PROBLEM("reload.problem", "problem"),

    HELP_PLAYER("help.player"),
    HELP_ADMIN("help.admin");

    private final String key;
    private final List<String> placeholders;

    Message(String key, String... placeholders) {
        this.key = key;
        this.placeholders = List.of(placeholders);
    }

    public String key() {
        return key;
    }

    /** {@link Messages#render}에 값을 넘기는 순서. */
    public List<String> placeholders() {
        return placeholders;
    }
}
