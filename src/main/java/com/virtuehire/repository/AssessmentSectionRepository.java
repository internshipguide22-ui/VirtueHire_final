package com.virtuehire.repository;

import com.virtuehire.model.AssessmentSection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AssessmentSectionRepository extends JpaRepository<AssessmentSection, Long> {
    List<AssessmentSection> findByAssessmentIdOrderBySectionNumberAsc(Long assessmentId);
}
