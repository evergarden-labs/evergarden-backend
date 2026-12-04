package com.evergarden.evergardenbackend.archive.entity;

/**
 * 테마 캔버스 위의 배치. 좌표와 크기는 그 쪽({@code page}) 안에서 폭을 1.0으로 본 비율이다(ADR-076).
 *
 * <p>JSONB 컬럼에 통째로 저장한다. 항목마다 컬럼을 여러 개 두는 대신
 * 한 덩어리로 다루는 이유는, 실시간 편집에서 이 값만 주고받기 때문이다(ADR-051).
 *
 * <p>{@code page}를 {@code Integer}로 받는 이유 — 요청에서 {@code page}를 빼거나, 이 컬럼을
 * 추가하기 전에 저장된 옛 JSONB 행을 읽으면 그 자리는 JSON이 아예 없다. Jackson은 레코드
 * 생성자 매개변수가 {@code int}처럼 원시형이면 "없음"을 자동으로 0으로 봐주지 않고
 * {@code MismatchedInputException}을 던진다(실제로 확인) — {@code Integer}로 받아 compact
 * constructor에서 {@code null}을 0으로 바꿔야 한다. 생성 후에는 {@link #page()}가 절대
 * {@code null}이 아니라고 보장되므로, 쓰는 쪽에서는 평소처럼 {@code int}처럼 다뤄도 된다.
 *
 * @param rotation 시계 방향 각도(도). 기본 0
 * @param page 놓인 쪽 번호(0부터). 기본 0
 */
public record ArchiveLayout(
        double x,
        double y,
        double width,
        double height,
        double rotation,
        Integer page) {

    public ArchiveLayout {
        page = (page == null) ? 0 : page;
    }

    /** {@code page}를 안 쓰던 기존 호출부(rotation만 다루는 테스트 등)를 위한 생성자 — page는 0이다. */
    public ArchiveLayout(double x, double y, double width, double height, double rotation) {
        this(x, y, width, height, rotation, 0);
    }

    public static ArchiveLayout of(double x, double y, double width, double height) {
        return new ArchiveLayout(x, y, width, height, 0, 0);
    }
}
