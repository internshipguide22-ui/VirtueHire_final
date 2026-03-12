package com.virtuehire.service;

import com.virtuehire.model.Question;
import com.virtuehire.model.AssessmentConfig;
import com.virtuehire.repository.QuestionRepository;
import com.virtuehire.repository.AssessmentConfigRepository;
import org.springframework.stereotype.Service;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.web.multipart.MultipartFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class QuestionService {

    private final QuestionRepository repo;
    private final AssessmentConfigRepository configRepo;

    public QuestionService(QuestionRepository repo, AssessmentConfigRepository configRepo) {
        this.repo = repo;
        this.configRepo = configRepo;
    }

    // ------------------- BASIC CRUD -------------------

    public List<Question> getAllQuestionsFromRepository() {
        return repo.findAll();
    }

    public Question getQuestionByIdFromRepository(Long id) {
        return repo.findById(id).orElse(null);
    }

    public void saveQuestionViaRepository(Question q) {
        repo.save(q);
    }

    public void deleteQuestionViaRepository(Long id) {
        repo.deleteById(id);
    }

    // ------------------- CSV UPLOAD -------------------

    public void saveQuestionsFromCSV(MultipartFile file, String testName) throws Exception {
        if (file.isEmpty()) {
            throw new RuntimeException("CSV file is empty.");
        }

        List<Question> questions = new ArrayList<>();

        try (java.io.Reader reader = new java.io.InputStreamReader(
                new org.apache.commons.io.input.BOMInputStream(file.getInputStream()));
                CSVParser csvParser = new CSVParser(reader,
                        CSVFormat.Builder.create().setHeader().setSkipHeaderRecord(true).setIgnoreHeaderCase(true).setTrim(true).build())) {

            for (CSVRecord record : csvParser) {
                // The requested simplified format: subject,text,option1,option2,option3,option4,correctAnswer
                String subject;
                String text;
                List<String> optionsList;
                String correctAnswer;

                if (record.isMapped("subject") && record.isMapped("text") && record.isMapped("option1")) {
                    subject = record.get("subject").trim();
                    text = record.get("text").trim();
                    optionsList = Arrays.asList(
                            record.get("option1").trim(),
                            record.get("option2").trim(),
                            record.get("option3").trim(),
                            record.get("option4").trim()
                    );
                    correctAnswer = record.get("correctAnswer").trim();
                } else {
                    // Skip rows that don't match the guaranteed format
                    continue; 
                }

                // Validation
                if (text.isBlank() || subject.isBlank() || optionsList.stream().anyMatch(String::isBlank)) {
                    continue;
                }

                // Construct mapping: CSV "subject" -> DB "subject" (which acts as Section Name now)
                Question q = new Question(1, text, optionsList, correctAnswer, subject, subject);
                
                if (!repo.existsByTextAndSubject(text, subject)) {
                    questions.add(q);
                }
            }
            repo.saveAll(questions);
        }
    }

    // ------------------- CONFIG MANAGEMENT -------------------

    public List<AssessmentConfig> getConfigs(String subject) {
        return configRepo.findBySubjectOrderBySectionNumberAsc(subject);
    }

    public void saveConfigs(List<AssessmentConfig> configs) {
        configRepo.saveAll(configs);
    }

    public void deleteAssessmentBySubject(String subject) {
        String normalized = normalizeSubject(subject);
        if (normalized != null) {
            List<Question> questions = repo.findBySubject(normalized);
            repo.deleteAll(questions);
            
            List<AssessmentConfig> configs = configRepo.findBySubjectOrderBySectionNumberAsc(normalized);
            configRepo.deleteAll(configs);
        }
    }

    // ------------------- CUSTOM QUERIES -------------------

    public List<String> getAllSubjects() {
        return repo.findAll().stream()
                .map(Question::getSubject)
                .distinct()
                .collect(Collectors.toList());
    }

    public List<String> getConfiguredSubjects() {
        return configRepo.findDistinctSubject();
    }

    public List<Question> getQuestionsBySubject(String subject) {
        return repo.findBySubject(subject);
    }

    public List<Question> getQuestionsBySubjectAndLevel(String subject, int level) {
        return repo.findBySubjectAndLevel(normalizeSubject(subject), level);
    }

    public String normalizeSubject(String subject) {
        if (subject == null)
            return null;
        List<String> validSubjects = getAllSubjects();
        for (String s : validSubjects) {
            if (s.equalsIgnoreCase(subject))
                return s;
        }
        return subject; // Fallback
    }

    // ------------------- ASSESSMENT EVALUATION -------------------

    public Map<String, Object> evaluateWithScore(String subject, int level, Map<String, String> answers) {
        String normalizedSubject = normalizeSubject(subject);
        List<Question> questions = repo.findBySubject(normalizedSubject);
        int correct = 0;

        for (Question q : questions) {
            String given = answers.get(q.getId().toString());
            if (given != null && given.equalsIgnoreCase(q.getCorrectAnswer())) {
                correct++;
            }
        }

        // 'Passed' logic is now handled loosely or at the controller level relative to the config limits.
        // We defer to the active AssessmentConfig size to calculate real percentages elsewhere.
        boolean passed = correct > 0;

        return Map.of(
                "score", correct,
                "passed", passed);
    }
}
