package com.mos.backend.studies.application;

import com.mos.backend.studies.infrastructure.StudyRepository;
import com.mos.backend.studies.infrastructure.viewcount.ViewCountRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;


@ExtendWith(MockitoExtension.class)
class ViewCountServiceTest {


    @Mock
    private StudyRepository studyRepository;

    @Mock
    private ViewCountRepository viewCountRepository;

    @InjectMocks
    private ViewCountService viewCountService;

    private static final String TEST_IP = "127.0.0.1";
    private static final long TEST_STUDY_ID = 1L;

    @Test
    @DisplayName("새로운 IP에서 조회 시 조회수가 증가해야 한다")
    void processView_newIpAddress_shouldIncreaseViewCount() {
        // Given
        when(viewCountRepository.existsByStudyIdAndIpAddress(TEST_STUDY_ID, TEST_IP)).thenReturn(Boolean.FALSE);

        // When
        viewCountService.handleViewCount(TEST_STUDY_ID, TEST_IP);

        // Then
        verify(viewCountRepository).saveViewRecord(TEST_STUDY_ID, TEST_IP);
        verify(studyRepository).increaseViewCount(TEST_STUDY_ID);
    }

    @Test
    @DisplayName("같은 IP에서 재조회 시 조회수가 증가하지 않아야 한다")
    void processView_existingIpAddress_shouldNotIncreaseViewCount() {
        // Given
        when(viewCountRepository.existsByStudyIdAndIpAddress(TEST_STUDY_ID, TEST_IP)).thenReturn(Boolean.TRUE);

        // When
        viewCountService.handleViewCount(TEST_STUDY_ID, TEST_IP);

        // Then
        verify(viewCountRepository, never()).saveViewRecord(TEST_STUDY_ID, TEST_IP);
        verify(studyRepository, never()).increaseViewCount(TEST_STUDY_ID);
    }

    @Test
    @DisplayName("Redis에 연결할 수 없으면 예외 없이 조회수만 증가하지 않아야 한다")
    void processView_redisFailure_shouldSkipViewCount() {
        // Given
        when(viewCountRepository.existsByStudyIdAndIpAddress(TEST_STUDY_ID, TEST_IP))
                .thenThrow(new RedisConnectionFailureException("Redis 연결 실패"));

        // When
        assertThatCode(() -> viewCountService.handleViewCount(TEST_STUDY_ID, TEST_IP)).doesNotThrowAnyException();

        // Then
        verify(studyRepository, never()).increaseViewCount(TEST_STUDY_ID);
    }

    @Test
    @DisplayName("조회수를 DB에 저장하다 난 예외는 숨기지 않아야 한다")
    void processView_databaseFailure_shouldThrow() {
        // Given
        when(viewCountRepository.existsByStudyIdAndIpAddress(TEST_STUDY_ID, TEST_IP)).thenReturn(Boolean.FALSE);
        doThrow(new DataAccessResourceFailureException("DB 연결 실패")).when(studyRepository).increaseViewCount(TEST_STUDY_ID);

        // When & Then
        assertThatThrownBy(() -> viewCountService.handleViewCount(TEST_STUDY_ID, TEST_IP))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }
}