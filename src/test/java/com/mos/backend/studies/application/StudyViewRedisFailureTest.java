package com.mos.backend.studies.application;

import com.mos.backend.hotstudies.infrastructure.HotStudyRepository;
import com.mos.backend.studies.StudyFixture;
import com.mos.backend.studies.application.responsedto.StudyResponseDto;
import com.mos.backend.studies.infrastructure.StudyRepository;
import com.mos.backend.testconfig.AbstractTestContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeout;

@SpringBootTest
@DirtiesContext
class StudyViewRedisFailureTest extends AbstractTestContainer {

    @Autowired
    private StudyService studyService;
    @Autowired
    private StudyRepository studyRepository;
    @Autowired
    private HotStudyRepository hotStudyRepository;

    private Long studyId;

    @BeforeEach
    void setUp() {
        studyId = studyRepository.save(StudyFixture.createStudiesPerCategoryWithCount(1).getFirst()).getId();
    }

    @Test
    @DisplayName("스터디를 조회하면 조회 수와 인기글 점수가 오른다")
    void get_increasesViewCountAndHotStudyScore() {
        // When
        studyService.get(studyId, new MockHttpServletRequest(), null);

        // Then
        assertThat(findViewCount()).isEqualTo(1);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(hotStudyRepository.readAll()).contains(studyId));
    }

    @Test
    @DisplayName("Redis가 응답하지 않아도 스터디 조회는 성공하고 조회 수만 오르지 않는다")
    void get_succeedsWhenRedisDoesNotRespond() {
        // Given
        redisContainer.getDockerClient().pauseContainerCmd(redisContainer.getContainerId()).exec();

        try {
            // When
            StudyResponseDto response = assertTimeout(Duration.ofSeconds(20),
                    () -> studyService.get(studyId, new MockHttpServletRequest(), null));

            // Then
            assertThat(response.getId()).isEqualTo(studyId);
            assertThat(findViewCount()).isZero();
        } finally {
            redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
        }
    }

    private int findViewCount() {
        return studyRepository.findById(studyId).orElseThrow().getViewCount();
    }
}
