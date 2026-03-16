package com.virtuehire.controller;

import com.virtuehire.model.Candidate;
import com.virtuehire.model.Question;
import com.virtuehire.model.AssessmentResult;
import com.virtuehire.service.AssessmentResultService;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.time.LocalDateTime;

import com.virtuehire.model.Assessment;
import com.virtuehire.model.AssessmentQuestion;
import com.virtuehire.model.AssessmentSection;
import com.virtuehire.repository.AssessmentQuestionRepository;
import com.virtuehire.service.AssessmentService;

@RestController
@RequestMapping("/api/assessment")
@CrossOrigin(origins = "http://localhost:3000", allowCredentials = "true")
public class AssessmentRestController {

    private final AssessmentResultService resultService;
    private final AssessmentService assessmentService;
    private final AssessmentQuestionRepository aqRepo;

    public AssessmentRestController(AssessmentResultService resultService,
            AssessmentService assessmentService,
            AssessmentQuestionRepository aqRepo) {
        this.resultService = resultService;
        this.assessmentService = assessmentService;
        this.aqRepo = aqRepo;
    }

    // CONFIGURED SUBJECTS
    @GetMapping("/subjects")
    public List<String> getConfiguredSubjects() {
        return assessmentService.getAllAssessmentNames();
    }

    // STATUS ENDPOINT
    @GetMapping("/status/{assessmentName}")
    public Map<String, Object> getStatus(@PathVariable String assessmentName, HttpSession session) {

        Candidate candidate = (Candidate) session.getAttribute("candidate");
        if (candidate == null)
            return Map.of("error", "Not logged in");

        List<AssessmentResult> results = resultService.getResults(candidate.getId(), assessmentName);
        
        Optional<Assessment> assessmentOpt = assessmentService.getAssessmentByName(assessmentName);
        if (assessmentOpt.isEmpty()) {
            return Map.of("error", "Assessment not found");
        }
        
        Assessment assessment = assessmentOpt.get();
        if (assessment.isLocked()) {
            return Map.of("error", "This assessment is currently locked by the administrator.");
        }
        List<AssessmentSection> sections = assessmentService.getAssessmentSections(assessment.getId());

        int nextLevel = 1;
        int totalSections = sections.isEmpty() ? 3 : sections.size(); // Default to 3 if no sections

        for (int lvl = 1; lvl <= totalSections; lvl++) {
            final int levelToCheck = lvl;
            boolean attempted = results.stream().anyMatch(r -> r.getLevel() == levelToCheck);
            boolean passed = results.stream()
                    .filter(r -> r.getLevel() == levelToCheck)
                    .anyMatch(r -> r.getScore() >= sections.get(levelToCheck - 1).getPassPercentage());

            if (!attempted || !passed) {
                nextLevel = lvl;
                break;
            }
        }

        return Map.of(
                "results", results,
                "nextLevel", nextLevel,
                "totalSections", totalSections,
                "configs", sections);
    }

    // FETCH QUESTIONS
    @GetMapping("/{assessmentName}/level/{level}")
    public Map<String, Object> getLevelQuestions(@PathVariable String assessmentName,
            @PathVariable int level,
            HttpSession session) {

        Candidate candidate = (Candidate) session.getAttribute("candidate");
        if (candidate == null)
            return Map.of("error", "Not logged in");

        if (resultService.hasAttempted(candidate.getId(), assessmentName, level)) {
            return Map.of("error", "Level already attempted");
        }

        Optional<AssessmentResult> prevResultOpt = resultService
                .getResults(candidate.getId(), assessmentName)
                .stream()
                .filter(r -> r.getLevel() == level - 1)
                .findFirst();

        if (level != 1 && prevResultOpt.isPresent()) {
            AssessmentResult prev = prevResultOpt.get();
            // Optional: get previous section's pass percentage. For now assuming 60 as fallback if unknown
            Optional<Assessment> aOpt = assessmentService.getAssessmentByName(assessmentName);
            int prevPassPct = 60;
            if (aOpt.isPresent()) {
                 List<AssessmentSection> prevSections = assessmentService.getAssessmentSections(aOpt.get().getId());
                 if (prevSections.size() >= level - 1) {
                     prevPassPct = prevSections.get(level - 2).getPassPercentage();
                 }
            }

            if (prev.getScore() < prevPassPct && prev.getLockedAt() != null) {
                LocalDateTime unlockTime = prev.getLockedAt().plusMinutes(3);
                if (LocalDateTime.now().isBefore(unlockTime)) {
                    long minutesLeft = java.time.Duration.between(LocalDateTime.now(), unlockTime).toMinutes();
                    return Map.of(
                            "error", "Level locked. Try again after " + minutesLeft + " minutes",
                            "minutesLeft", minutesLeft);
                }
            }
        }

        // Fetch section config to determine question source
        Optional<Assessment> assessmentOpt = assessmentService.getAssessmentByName(assessmentName);
        if (assessmentOpt.isEmpty()) {
            return Map.of("error", "Assessment not found");
        }
        Assessment assessment = assessmentOpt.get();
        if (assessment.isLocked()) {
            return Map.of("error", "This assessment is currently locked by the administrator.");
        }
        List<AssessmentSection> sections = assessmentService.getAssessmentSections(assessment.getId());
        
        if (sections.size() < level) {
            return Map.of("error", "Section not found");
        }
        
        AssessmentSection section = sections.get(level - 1);
        
        String sectionName = section.getSubject(); // Reusing subject as section name for now
        int timeLimit = section.getSectionTime();

        // Fetch questions directly to avoid lazy loading issues
        List<Question> questions = aqRepo.findQuestionsBySectionId(section.getId());
        
        if (questions.isEmpty())
            return Map.of("message", "No questions found for " + sectionName);

        return Map.of(
                "subject", assessmentName,
                "level", level,
                "sectionName", sectionName,
                "timeLimit", timeLimit,
                "questions", questions);
    }

    // SUBMISSION DTO
    public static class SubmissionRequest {
        public Map<String, String> answers;
        public Integer violations;
        public String lastActivity;
        public Boolean isAutoSubmit;
        public Boolean isAutoSave;
    }

    // SUBMIT ANSWERS
    @PostMapping("/{assessmentName}/submit/{level}")
    public Map<String, Object> submitAnswers(@PathVariable String assessmentName,
            @PathVariable int level,
            @RequestBody SubmissionRequest request,
            @RequestParam(required = false) boolean autosave,
            HttpSession session) {

        try {
            Candidate candidate = (Candidate) session.getAttribute("candidate");
            if (candidate == null)
                return Map.of("error", "Not logged in (Session may have expired)");

            if (!autosave && resultService.hasAttempted(candidate.getId(), assessmentName, level)) {
                return Map.of("error", "Level already submitted");
            }
            
            Map<String, String> answers = request.answers;
            if (answers == null) answers = new HashMap<>();

            Map<String, String> formattedAnswers = new HashMap<>();
            for (String key : answers.keySet()) {
                if (key == null) continue;
                String cleanKey = key.startsWith("q") ? key.substring(1) : key;
                formattedAnswers.put(cleanKey, answers.get(key));
            }

            Optional<Assessment> assessmentOpt = assessmentService.getAssessmentByName(assessmentName);
            if (assessmentOpt.isEmpty()) {
                return Map.of("error", "Assessment not found");
            }
            Assessment assessment = assessmentOpt.get();
            List<AssessmentSection> sections = assessmentService.getAssessmentSections(assessment.getId());
            
            if (sections.size() < level) {
                return Map.of("error", "Section not found");
            }
            
            AssessmentSection section = sections.get(level - 1);
            
            // If it's just an autosave, we might just want to acknowledge it for now
            // or store it in a temporary session/table. 
            // For now, let's just evaluate and return current progress if it's autosave
            // but ONLY save the result to DB if it's a FINAL submission.
            
            List<AssessmentQuestion> aqs = aqRepo.findBySectionId(section.getId());
            int correctAnswers = 0;
            
            for (AssessmentQuestion aq : aqs) {
                Question q = aq.getQuestion();
                String given = formattedAnswers.get(q.getId().toString());
                if (given != null && given.equalsIgnoreCase(q.getCorrectAnswer())) {
                    correctAnswers++;
                }
            }

            int actualQuestionsInTest = section.getQuestionCount();

            int percentageScore = actualQuestionsInTest != 0
                    ? (int) Math.round(((double) correctAnswers / actualQuestionsInTest) * 100)
                    : 0;

            boolean passed = percentageScore >= section.getPassPercentage();

            if (!autosave) {
                AssessmentResult saved = resultService.saveResult(candidate.getId(), assessmentName, level,
                        percentageScore);
                
                return Map.of(
                        "subject", assessmentName,
                        "level", level,
                        "score", saved.getScore(),
                        "passed", passed);
            } else {
                return Map.of(
                    "status", "autosaved",
                    "currentScore", percentageScore,
                    "passed", passed
                );
            }
        } catch (Exception e) {
            e.printStackTrace();
            return Map.of("error", "Internal Server Error: " + e.getMessage());
        }
    }

    // ALL RESULTS
    @GetMapping("/results")
    public Object getAllResults(HttpSession session) {

        Candidate candidate = (Candidate) session.getAttribute("candidate");
        if (candidate == null)
            return Map.of("error", "Not logged in");

        return resultService.getResults(candidate.getId(), null);
    }

    // RESULTS BY SUBJECT
    @GetMapping("/results/{subject}")
    public Object getResultsBySubject(@PathVariable String subject, HttpSession session) {

        Candidate candidate = (Candidate) session.getAttribute("candidate");
        if (candidate == null)
            return Map.of("error", "Not logged in");

        return resultService.getResults(candidate.getId(), subject);
    }
}
