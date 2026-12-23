package com.mos.backend.studies.application;

import com.mos.backend.studies.infrastructure.StudyRepository;
import com.mos.backend.studies.infrastructure.viewcount.ViewCountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ViewCountService {

    private final StudyRepository studyRepository;
    private final ViewCountRepository viewCountRepository;

    @Transactional
    public void handleViewCount(Long studyId, String ipAddress) {
        try {
            if (!isCountable(studyId, ipAddress)) {
                return;
            }
            saveViewRecord(studyId, ipAddress);
        } catch (DataAccessException e) {
            // Redis 장애로 중복 조회를 확인할 수 없으면 조회 수만 올리지 않고 조회는 계속한다
            log.warn("조회 기록 확인 실패. studyId: {}", studyId, e);
            return;
        }
        increaseViewCount(studyId);
    }

    public boolean isCountable(Long studyId, String ipAddress) {
        return !viewCountRepository.existsByStudyIdAndIpAddress(studyId, ipAddress);
    }

    private void saveViewRecord(Long studyId, String ipAddress) {
        viewCountRepository.saveViewRecord(studyId, ipAddress);
    }

    private void increaseViewCount(long studyId) {
        studyRepository.increaseViewCount(studyId);
    }
}
