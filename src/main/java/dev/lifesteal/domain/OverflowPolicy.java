package dev.lifesteal.domain;

/** 킬러가 더 받을 수 없는 하트를 처리하는 방법. */
public enum OverflowPolicy {
    /** 피해자가 죽은 위치에 하트 아이템으로 떨어뜨린다. */
    DROP_HEART_ITEM,
    /** 하트를 소멸시킨다. */
    DISCARD
}
