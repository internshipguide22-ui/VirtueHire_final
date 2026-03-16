package com.virtuehire.service;

import com.virtuehire.model.Assessment;
import com.virtuehire.model.AssessmentQuestion;
import com.virtuehire.model.AssessmentSection;
import com.virtuehire.model.Question;
import com.virtuehire.repository.AssessmentQuestionRepository;
import com.virtuehire.repository.AssessmentRepository;
import com.virtuehire.repository.AssessmentSectionRepository;
import com.virtuehire.repository.QuestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AssessmentService {

    private final AssessmentRepository assessmentRepo;
    private final AssessmentSectionRepository sectionRepo;
    private final AssessmentQuestionRepository aqRepo;
    private final QuestionRepository questionRepo;

    public AssessmentService(AssessmentRepository assessmentRepo,
                             AssessmentSectionRepository sectionRepo,
                             AssessmentQuestionRepository aqRepo,
                             QuestionRepository questionRepo) {
        this.assessmentRepo = assessmentRepo;
        this.sectionRepo = sectionRepo;
        this.aqRepo = aqRepo;
        this.questionRepo = questionRepo;
    }

    @Transactional
    public Assessment createAssessment(String name, String description, List<Map<String, Object>> sectionsData) {
        // Validation step
        for (Map<String, Object> sec : sectionsData) {
            String subject = (String) sec.get("subject");
            int requestedCount = (Integer) sec.get("questionCount");

            long availableCount = questionRepo.findBySubject(subject).size();
            if (availableCount < requestedCount) {
                throw new RuntimeException("Only " + availableCount + " questions available for " + subject + ".");
            }
        }

        // 1. Create Assessment
        Assessment assessment = new Assessment(name, description);
        assessment = assessmentRepo.save(assessment);

        // 2. Iterate sections, save sections, assign random questions
        int sectionNumber = 1;
        for (Map<String, Object> sec : sectionsData) {
            String subject = (String) sec.get("subject");
            int requestedCount = (Integer) sec.get("questionCount");
            int timeLimit = (Integer) sec.get("timeLimit");
            int passPercentage = (Integer) sec.get("passPercentage");

            AssessmentSection section = new AssessmentSection(assessment, sectionNumber++, subject, requestedCount, timeLimit, passPercentage);
            section = sectionRepo.save(section);

            // Fetch and shuffle questions
            List<Question> availableQs = questionRepo.findBySubject(subject);
            Collections.shuffle(availableQs);
            
            List<Question> selectedQs = availableQs.subList(0, requestedCount);

            List<AssessmentQuestion> aqs = new ArrayList<>();
            for (Question q : selectedQs) {
                aqs.add(new AssessmentQuestion(assessment, section, q));
            }
            aqRepo.saveAll(aqs);
        }

        return assessment;
    }

    public List<Assessment> getAllAssessments() {
        return assessmentRepo.findAll();
    }
    
    public Optional<Assessment> getAssessmentByName(String name) {
        return assessmentRepo.findByAssessmentName(name);
    }
    
    public List<String> getAllAssessmentNames() {
        return assessmentRepo.findAll().stream()
                             .map(Assessment::getAssessmentName)
                             .distinct()
                             .toList();
    }
    
    public List<AssessmentSection> getAssessmentSections(Long assessmentId) {
        return sectionRepo.findByAssessmentIdOrderBySectionNumberAsc(assessmentId);
    }

    public void deleteAssessment(Long id) {
        List<AssessmentQuestion> aqs = aqRepo.findByAssessmentId(id);
        aqRepo.deleteAll(aqs);

        List<AssessmentSection> sections = sectionRepo.findByAssessmentIdOrderBySectionNumberAsc(id);
        sectionRepo.deleteAll(sections);

        assessmentRepo.deleteById(id);
    }

    @Transactional
    public void toggleLock(Long id, boolean lock) {
        Assessment a = assessmentRepo.findById(id).orElseThrow(() -> new RuntimeException("Assessment not found"));
        a.setLocked(lock);
        assessmentRepo.save(a);
    }
}
