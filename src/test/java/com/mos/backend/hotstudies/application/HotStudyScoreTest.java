package com.mos.backend.hotstudies.application;

import com.mos.backend.common.EntitySaver;
import com.mos.backend.hotstudies.infrastructure.HotStudyRepository;
import com.mos.backend.studies.entity.Study;
import com.mos.backend.studyjoins.application.StudyJoinService;
import com.mos.backend.studyjoins.entity.StudyJoinStatus;
import com.mos.backend.studyjoins.infrastructure.StudyJoinRepository;
import com.mos.backend.testconfig.AbstractTestContainer;
import com.mos.backend.users.entity.User;
import com.mos.backend.userstudylikes.application.UserStudyLikeService;
import com.mos.backend.userstudylikes.entity.UserStudyLike;
import com.mos.backend.userstudylikes.infrastructure.UserStudyLikeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@DirtiesContext
class HotStudyScoreTest extends AbstractTestContainer {

    private static final long JOIN_SCORE = 5;

    @Autowired
    private StudyJoinService studyJoinService;
    @Autowired
    private StudyJoinRepository studyJoinRepository;
    @Autowired
    private UserStudyLikeService userStudyLikeService;
    @Autowired
    private UserStudyLikeRepository userStudyLikeRepository;
    @Autowired
    private HotStudyScoreCalculator hotStudyScoreCalculator;
    @Autowired
    private HotStudyRepository hotStudyRepository;
    @Autowired
    private EntitySaver entitySaver;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("스터디 참가를 신청하면 인기글 점수가 5점 오르고 취소하면 다시 내려간다")
    void joinAndCancel_updatesHotStudyScore() {
        // Given
        Long userId = entitySaver.saveUser().getId();
        Long studyId = entitySaver.saveStudy().getId();

        // When
        studyJoinService.joinStudy(userId, studyId, List.of());

        // Then
        awaitScore(studyId, JOIN_SCORE);

        // When
        Long studyJoinId = studyJoinRepository.findAllByStudyIdAndStatus(studyId, null).getFirst().getId();
        cancel(userId, studyId, studyJoinId);

        // Then
        awaitScore(studyId, 0);
    }

    @Test
    @DisplayName("그날 참가 기록이 없는 스터디의 신청을 취소해도 점수가 오르지 않는다")
    void cancelJoinWithoutJoinToday_doesNotIncreaseScore() {
        // Given
        User user = entitySaver.saveUser();
        Study study = entitySaver.saveStudy();
        Long studyJoinId = entitySaver.saveStudyJoin(user, study, StudyJoinStatus.PENDING).getId();

        // When
        cancel(user.getId(), study.getId(), studyJoinId);

        // Then
        assertScoreIsZeroAfterUpdate(study.getId());
    }

    @Test
    @DisplayName("그날 좋아요 기록이 없는 스터디의 좋아요를 취소해도 점수가 오르지 않는다")
    void unlikeWithoutLikeToday_doesNotIncreaseScore() {
        // Given
        User user = entitySaver.saveUser();
        Study study = entitySaver.saveStudy();
        userStudyLikeRepository.save(UserStudyLike.create(user, study));

        // When
        userStudyLikeService.unlike(study.getId(), user.getId());

        // Then
        assertScoreIsZeroAfterUpdate(study.getId());
    }

    private void awaitScore(Long studyId, long score) {
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(hotStudyScoreCalculator.calculate(studyId)).isEqualTo(score));
    }

    private void assertScoreIsZeroAfterUpdate(Long studyId) {
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(hotStudyRepository.readAll()).contains(studyId));
        assertThat(hotStudyScoreCalculator.calculate(studyId)).isZero();
    }

    private void cancel(Long userId, Long studyId, Long studyJoinId) {
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(userId, "", List.of()));

        // 권한 확인에서 신청자를 지연 로딩하므로 실제 요청처럼 세션을 열어 둔다
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> studyJoinService.cancelStudyJoin(studyId, studyJoinId));
    }
}
