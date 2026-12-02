package com.evergarden.evergardenbackend.archive.entity;

/** 아카이브 테마. 책자·폴라로이드·앨범·스크랩북(ARCH-01). */
public enum ArchiveTheme {
    BOOK,
    POLAROID,
    ALBUM,
    SCRAPBOOK;

    /**
     * 디자인 키 접두어(ADR-071). BOOK·ALBUM은 표지 디자인 목록을 공유해 같은
     * 접두어를 쓴다 — enum 이름에서 자동으로 유도되지 않는 명시적 매핑이다.
     */
    public String designKeyPrefix() {
        return switch (this) {
            case BOOK, ALBUM -> "cover_";
            case POLAROID -> "polaroid_";
            case SCRAPBOOK -> "tape_";
        };
    }

    /** {@code designKey}가 이 테마의 접두어로 시작하는지. */
    public boolean matchesDesignKey(String designKey) {
        return designKey != null && designKey.startsWith(designKeyPrefix());
    }
}
