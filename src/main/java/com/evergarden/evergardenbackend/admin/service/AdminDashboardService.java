package com.evergarden.evergardenbackend.admin.service;

import com.evergarden.evergardenbackend.admin.dto.AdminDashboard;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.community.entity.PostStatus;
import com.evergarden.evergardenbackend.community.repository.PostRepository;
import com.evergarden.evergardenbackend.report.entity.Report;
import com.evergarden.evergardenbackend.report.entity.ReportStatus;
import com.evergarden.evergardenbackend.report.entity.SanctionType;
import com.evergarden.evergardenbackend.report.repository.ReportRepository;
import com.evergarden.evergardenbackend.report.repository.SanctionRepository;
import com.evergarden.evergardenbackend.trip.repository.TripRepository;
import com.evergarden.evergardenbackend.user.entity.UserStatus;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 대시보드 현황 숫자(ADMIN-03).
 *
 * <p>매번 실시간 {@code COUNT(*)}로 계산한다. 지금 데이터량에선 문제없고,
 * 커지면 그때 캐시나 집계 테이블을 고려한다 — 미리 만들지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDashboardService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final UserRepository userRepository;
    private final ArchiveRepository archiveRepository;
    private final TripRepository tripRepository;
    private final PostRepository postRepository;
    private final ReportRepository reportRepository;
    private final SanctionRepository sanctionRepository;

    public AdminDashboard getDashboard() {
        // "이번 주"는 KST 월요일 00:00 기준이다. createdAt은 서버 시스템 타임존의
        // 벽시계 값으로 저장되므로(@CreatedDate → LocalDateTime.now()), KST 경계를
        // 그 시스템 타임존의 같은 시각으로 환산해야 서버가 UTC로 떠 있어도 안 틀린다.
        ZonedDateTime weekStartKst = ZonedDateTime.now(KST)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .toLocalDate().atStartOfDay(KST);
        LocalDateTime weekStart = weekStartKst.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        LocalDateTime weekEnd = weekStartKst.plusWeeks(1)
                .withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();

        return new AdminDashboard(
                (int) userRepository.countByStatusNot(UserStatus.WITHDRAWN),
                (int) userRepository.countByCreatedAtGreaterThanEqual(LocalDate.now().atStartOfDay()),
                (int) reportRepository.countByStatus(ReportStatus.PENDING),
                (int) userRepository.countByStatusIn(List.of(UserStatus.WARNED, UserStatus.BLOCKED)),
                (int) archiveRepository.count(),
                (int) tripRepository.count(),
                (int) postRepository.countByStatus(PostStatus.ACTIVE),
                reportRepository.findFirstByStatusOrderByCreatedAtAsc(ReportStatus.PENDING)
                        .map(Report::getCreatedAt)
                        .orElse(null),
                (int) sanctionRepository.countByTypeAndCreatedAtBetween(SanctionType.BLOCK, weekStart, weekEnd));
    }
}
