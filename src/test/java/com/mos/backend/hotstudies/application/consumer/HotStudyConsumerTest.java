package com.mos.backend.hotstudies.application.consumer;

import com.mos.backend.common.config.AsyncConfig;
import com.mos.backend.common.event.Event;
import com.mos.backend.common.event.EventType;
import com.mos.backend.hotstudies.application.HotStudyService;
import com.mos.backend.hotstudies.entity.HotStudyEventType;
import com.mos.backend.studies.application.event.StudyDeletedEventPayload;
import com.mos.backend.studies.application.event.StudyViewedEventPayload;
import com.mos.backend.studyjoins.application.event.StudyJoinEventPayloadWithNotification;
import com.mos.backend.userstudylikes.application.event.StudyLikeEventPayload;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringJUnitConfig
class HotStudyConsumerTest {

    private static final Long USER_ID = 1L;
    private static final Long STUDY_ID = 1L;

    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @MockitoBean
    private HotStudyService hotStudyService;

    static Stream<Arguments> hotStudyEvents() {
        return Stream.of(
                Arguments.of(HotStudyEventType.VIEW, new Event<>(EventType.STUDY_VIEWED, new StudyViewedEventPayload(HotStudyEventType.VIEW, STUDY_ID))),
                Arguments.of(HotStudyEventType.JOIN, new Event<>(EventType.STUDY_JOINED, new StudyJoinEventPayloadWithNotification(USER_ID, HotStudyEventType.JOIN, STUDY_ID))),
                Arguments.of(HotStudyEventType.LIKE, new Event<>(EventType.STUDY_LIKED, new StudyLikeEventPayload(HotStudyEventType.LIKE, STUDY_ID))),
                Arguments.of(HotStudyEventType.DELETE, new Event<>(EventType.STUDY_DELETED, new StudyDeletedEventPayload(HotStudyEventType.DELETE, USER_ID, STUDY_ID)))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("hotStudyEvents")
    @DisplayName("점수 갱신이 실패해도 트랜잭션은 커밋된다")
    void scoreFailure_doesNotRollbackTransaction(HotStudyEventType type, Event<?> event) {
        // Given
        doThrow(new RedisConnectionFailureException("Redis 연결 실패")).when(hotStudyService).handleEvent(any(), any());

        // When & Then
        assertThatCode(() -> publishInTransaction(event)).doesNotThrowAnyException();
        verify(hotStudyService, timeout(1000)).handleEvent(type, STUDY_ID);
    }

    @Test
    @DisplayName("트랜잭션이 롤백되면 점수를 갱신하지 않는다")
    void rollback_doesNotUpdateScore() {
        // When
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            eventPublisher.publishEvent(viewedEvent());
            status.setRollbackOnly();
        });

        // Then
        verify(hotStudyService, after(300).never()).handleEvent(any(), any());
    }

    @Test
    @DisplayName("요청은 점수 갱신이 끝나기를 기다리지 않는다")
    void request_doesNotWaitForScoreUpdate() {
        // Given
        CountDownLatch redisResponse = new CountDownLatch(1);
        doAnswer(invocation -> {
            redisResponse.await();
            return null;
        }).when(hotStudyService).handleEvent(any(), any());

        // When & Then
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(3), () -> publishInTransaction(viewedEvent()));
            verify(hotStudyService, timeout(1000)).handleEvent(HotStudyEventType.VIEW, STUDY_ID);
        } finally {
            redisResponse.countDown();
        }
    }

    private void publishInTransaction(Event<?> event) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> eventPublisher.publishEvent(event));
    }

    private Event<StudyViewedEventPayload> viewedEvent() {
        return new Event<>(EventType.STUDY_VIEWED, new StudyViewedEventPayload(HotStudyEventType.VIEW, STUDY_ID));
    }

    @Configuration
    @EnableTransactionManagement
    @Import({AsyncConfig.class, HotStudyConsumer.class})
    static class TestConfig {

        @Bean
        DataSource dataSource() {
            return new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).build();
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }
    }
}
