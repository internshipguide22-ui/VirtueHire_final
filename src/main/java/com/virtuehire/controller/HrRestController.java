package com.virtuehire.controller;

import com.virtuehire.model.Candidate;
import com.virtuehire.model.Hr;
import com.virtuehire.model.Question;
import com.virtuehire.service.CandidateService;
import com.virtuehire.service.HrService;
import com.virtuehire.service.QuestionService;
import com.virtuehire.service.AssessmentResultService;
import com.virtuehire.service.AssessmentService;
import com.virtuehire.model.Assessment;
import com.virtuehire.model.AssessmentSection;
import com.virtuehire.repository.AssessmentSectionRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@RestController
@RequestMapping("/api/hrs")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:3001"}, allowCredentials = "true")
public class HrRestController {

    private final HrService hrService;
    private final CandidateService candidateService;
    private final QuestionService questionService;
    private final AssessmentResultService assessmentResultService;
    private final AssessmentService assessmentService;
    private final AssessmentSectionRepository assessmentSectionRepository;
    private final Path uploadDir;

    public HrRestController(HrService hrService, CandidateService candidateService,
            QuestionService questionService, AssessmentResultService assessmentResultService,
            AssessmentService assessmentService,
            AssessmentSectionRepository assessmentSectionRepository,
            @Value("${file.upload-dir}") String uploadDirPath) {
        this.hrService = hrService;
        this.candidateService = candidateService;
        this.questionService = questionService;
        this.assessmentResultService = assessmentResultService;
        this.assessmentService = assessmentService;
        this.assessmentSectionRepository = assessmentSectionRepository;
        this.uploadDir = Paths.get(uploadDirPath);
    }

    // ------------------ REGISTER HR ------------------
    @PostMapping(value = "/register", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> registerHr(
            @ModelAttribute Hr hr,
            @RequestParam("idProof") MultipartFile idProofFile) throws IOException {

        if (!hr.getPassword().equals(hr.getConfirmPassword()))
            return ResponseEntity.badRequest().body(Map.of("error", "Passwords do not match"));

        if (hrService.findByEmail(hr.getEmail()).isPresent())
            return ResponseEntity.badRequest().body(Map.of("error", "Email already registered"));

        if (!Files.exists(uploadDir))
            Files.createDirectories(uploadDir);

        if (idProofFile != null && !idProofFile.isEmpty()) {
            String fileName = System.currentTimeMillis() + "_" + idProofFile.getOriginalFilename();
            Path path = uploadDir.resolve(fileName);
            idProofFile.transferTo(path.toFile());
            hr.setIdProofPath(fileName);
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "ID proof is required"));
        }

        hrService.save(hr);
        hrService.sendVerificationMail(hr);
        return ResponseEntity.ok(Map.of("message",
                "Registration successful! Please verify your email first (check inbox), then wait for admin approval."));
    }

    // ------------------ VERIFY HR EMAIL ------------------
    @PostMapping("/verify-email")
    public ResponseEntity<?> verifyEmail(@RequestBody Map<String, String> request) {
        String email = request.get("email");
        String code = request.get("code");
        boolean verified = hrService.verifyEmail(email, code);
        if (verified) {
            return ResponseEntity
                    .ok(Map.of("message", "Email verified successfully! Admin will now review your application."));
        } else {
            return ResponseEntity.status(400).body(Map.of("error", "Invalid verification code"));
        }
    }

    // ------------------ LOGIN HR ------------------
    @PostMapping("/login")
    public ResponseEntity<?> loginHr(@RequestParam String email,
            @RequestParam String password,
            HttpSession session) {

        Hr hr = hrService.login(email, password);
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Invalid email or password"));

        if (!hr.getVerified())
            return ResponseEntity.status(403)
                    .body(Map.of("error", "Your account is not verified yet. Please wait for admin approval."));

        // Store HR in session
        session.setAttribute("hr", hr);

        return ResponseEntity.ok(Map.of(
                "message", "Login successful",
                "hr", hr));
    }

    // ------------------ HR DASHBOARD ------------------
    @GetMapping("/dashboard")
    public ResponseEntity<?> hrDashboard(HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        if (hr.getId() != null && hr.getId() > 0) {
            hr = hrService.findById(hr.getId()).orElse(null);
            session.setAttribute("hr", hr);
        }

        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "HR account not found"));

        return ResponseEntity.ok(Map.of(
                "hr", hr,
                "planDisplay", hrService.getPlanDisplayName(hr)));
    }

    // ------------------ GET ALL CANDIDATES ------------------
    @GetMapping("/candidates")
    public ResponseEntity<?> getCandidates(HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        List<Candidate> candidates = candidateService.findAll();
        return ResponseEntity.ok(Map.of(
                "hr", hr,
                "candidates", candidates));
    }

    // ------------------ VIEW SINGLE CANDIDATE ------------------
    @GetMapping("/candidates/{candidateId}")
    public ResponseEntity<?> viewCandidate(@PathVariable Long candidateId, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        // Bypass plan limit check for testing detailed results
        // if (!hrService.canViewCandidateDetails(hr)) {
        //     session.setAttribute("pendingCandidateId", candidateId);
        //     return ResponseEntity.status(403).body(Map.of(
        //             "error", "Active plan required",
        //             "redirectTo", "/payments/plans"));
        // }
        //
        // hrService.consumeView(hr);
        session.setAttribute("hr", hr);

        Candidate candidate = candidateService.findById(candidateId).orElse(null);
        if (candidate == null)
            return ResponseEntity.status(404).body(Map.of("error", "Candidate not found"));

        // Build enriched result list with real section name from AssessmentSection
        var rawResults = assessmentResultService.getCandidateResults(candidateId);
        List<Map<String, Object>> enrichedResults = new ArrayList<>();
        for (var r : rawResults) {
            // AssessmentResult.subject = assessmentName, .level = sectionNumber
            // AssessmentSection.subject = real section subject (e.g. "Aptitude", "Vocabulary")
            String sectionName = assessmentSectionRepository
                .findByAssessmentNameAndSectionNumber(r.getSubject(), r.getLevel())
                .map(AssessmentSection::getSubject)
                .orElse("Section " + r.getLevel());

            Map<String, Object> row = new HashMap<>();
            row.put("subject", r.getSubject());
            row.put("level", r.getLevel());
            row.put("score", r.getScore());
            row.put("attemptedAt", r.getAttemptedAt());
            row.put("sectionName", sectionName);
            enrichedResults.add(row);
        }

        return ResponseEntity.ok(Map.of(
                "candidate", candidate,
                "detailedResults", enrichedResults,
                "canView", true));
    }

    // ------------------ DOWNLOAD RESUME ------------------
    @GetMapping("/candidates/{candidateId}/resume")
    public ResponseEntity<Resource> downloadResume(@PathVariable Long candidateId, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null || !hrService.canViewCandidateDetails(hr))
            return ResponseEntity.status(401).build();

        Candidate candidate = candidateService.findById(candidateId).orElse(null);
        if (candidate == null || candidate.getResumePath() == null)
            return ResponseEntity.notFound().build();

        try {
            Path filePath = uploadDir.resolve(candidate.getResumePath()).normalize();
            Resource resource = new UrlResource(filePath.toUri());
            if (!resource.exists())
                return ResponseEntity.notFound().build();

            hrService.consumeView(hr);
            session.setAttribute("hr", hr);

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + resource.getFilename() + "\"")
                    .body(resource);

        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    // ------------------ SEARCH / FILTER CANDIDATES ------------------
    @GetMapping("/candidates/search")
    public ResponseEntity<?> searchCandidates(
            @RequestParam(required = false) String skills,
            @RequestParam(required = false) String experienceLevel,
            @RequestParam(required = false) Integer minScore,
            HttpSession session) {

        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));
        }

        // Call CandidateService to get filtered candidates
        List<Candidate> candidates = candidateService.searchCandidates(skills, experienceLevel, minScore);

        // Return filtered candidates along with search params for frontend reference
        return ResponseEntity.ok(Map.of(
                "hr", hr,
                "candidates", candidates,
                "filters", Map.of(
                        "skills", skills,
                        "experienceLevel", experienceLevel,
                        "minScore", minScore)));
    }

    // ------------------ QUESTION UPLOAD ------------------
    @PostMapping("/questions/upload-csv")
    public ResponseEntity<?> uploadQuestions(@RequestParam("file") MultipartFile file,
            @RequestParam("testName") String testName, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        try {
            questionService.saveQuestionsFromCSV(file, testName);
            return ResponseEntity.ok(Map.of("message", "Questions uploaded successfully for " + testName));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Map.of("error", "Error uploading CSV: " + e.getMessage()));
        }
    }

    // ------------------ ASSESSMENT CONFIG ------------------
    @PostMapping("/assessments/create")
    @SuppressWarnings("unchecked")
    public ResponseEntity<?> createAssessment(@RequestBody Map<String, Object> payload, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        try {
            String assessmentName = (String) payload.get("assessmentName");
            String description = (String) payload.getOrDefault("description", "");
            List<Map<String, Object>> sections = (List<Map<String, Object>>) payload.get("sections");
            
            if (assessmentName == null || assessmentName.trim().isEmpty() || sections == null || sections.isEmpty()) {
                 return ResponseEntity.badRequest().body(Map.of("error", "Invalid assessment data."));
            }

            Assessment assessment = assessmentService.createAssessment(assessmentName, description, sections);
            return ResponseEntity.ok(Map.of("message", "Assessment created successfully", "assessmentId", assessment.getId()));
        } catch (RuntimeException e) {
             return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500).body(Map.of("error", "Failed to create assessment: " + e.getMessage()));
        }
    }

    @GetMapping("/subjects")
    public ResponseEntity<?> getSubjects() {
        return ResponseEntity.ok(Map.of("subjects", questionService.getAllSubjects()));
    }

    @GetMapping("/subjects-info")
    public ResponseEntity<?> getSubjectsInfo(HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        List<String> subjects = questionService.getAllSubjects();
        List<Map<String, Object>> infoList = new ArrayList<>();
        
        for (String sub : subjects) {
            int count = questionService.getQuestionsBySubject(sub).size();
            infoList.add(Map.of("subject", sub, "count", count));
        }
        return ResponseEntity.ok(Map.of("subjects", infoList));
    }

    // ------------------ GET QUESTIONS FOR BANK ------------------
    @GetMapping("/questions/bank")
    public ResponseEntity<?> getQuestionsBySubject(@RequestParam String subject, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        List<Question> questions = questionService.getQuestionsBySubject(subject);
        return ResponseEntity.ok(Map.of("questions", questions));
    }

    // ------------------ GET DISTINCT SECTIONS FOR SUBJECT ------------------
    @GetMapping("/questions/sections")
    public ResponseEntity<?> getQuestionSections(@RequestParam String subject, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        List<Question> questions = questionService.getQuestionsBySubject(subject);
        
        // Group by level and section name to find available counts
        Map<Integer, Map<String, Object>> sectionsMap = new HashMap<>();
        
        for (Question q : questions) {
            int level = q.getLevel();
            String name = q.getSectionName() != null ? q.getSectionName() : "Phase " + level;
            
            if (!sectionsMap.containsKey(level)) {
                Map<String, Object> newSection = new HashMap<>();
                newSection.put("level", level);
                newSection.put("sectionName", name);
                newSection.put("availableQuestions", 0);
                sectionsMap.put(level, newSection);
            }
            
            Map<String, Object> sectionData = sectionsMap.get(level);
            sectionData.put("availableQuestions", (int) sectionData.get("availableQuestions") + 1);
        }
        
        List<Map<String, Object>> sections = new ArrayList<>(sectionsMap.values());
        sections.sort(Comparator.comparingInt(s -> (int) s.get("level")));

        return ResponseEntity.ok(Map.of("sections", sections));
    }

    // ------------------ LIVE ASSESSMENTS OVERVIEW ------------------
    @GetMapping("/assessments/live")
    public ResponseEntity<?> getLiveAssessments(HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        List<Assessment> assessments = assessmentService.getAllAssessments();
        List<Map<String, Object>> liveList = new ArrayList<>();

        for (Assessment a : assessments) {
            List<AssessmentSection> sections = assessmentService.getAssessmentSections(a.getId());
            int totalQuestions = sections.stream().mapToInt(AssessmentSection::getQuestionCount).sum();
            int totalTime = sections.stream().mapToInt(AssessmentSection::getSectionTime).sum();

            liveList.add(Map.of(
                "id", a.getId(),
                "assessmentName", a.getAssessmentName(),
                "description", a.getDescription() != null ? a.getDescription() : "",
                "sectionCount", sections.size(),
                "totalQuestions", totalQuestions,
                "totalTime", totalTime,
                "isLocked", a.isLocked()
            ));
        }

        return ResponseEntity.ok(Map.of("assessments", liveList));
    }

    // ------------------ DELETE ASSESSMENT ------------------
    @DeleteMapping("/assessments/{id}")
    public ResponseEntity<?> deleteAssessment(@PathVariable Long id, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        try {
            assessmentService.deleteAssessment(id);
            return ResponseEntity.ok(Map.of("message", "Assessment deleted successfully."));
        } catch(Exception e) {
            return ResponseEntity.status(500).body(Map.of("error", "Failed to delete assessment."));
        }
    }

    // ------------------ LOCK/UNLOCK ASSESSMENT ------------------
    @PutMapping("/assessments/{id}/lock")
    public ResponseEntity<?> toggleLock(@PathVariable Long id, @RequestParam boolean lock, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null) return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        try {
            assessmentService.toggleLock(id, lock);
            return ResponseEntity.ok(Map.of("message", "Assessment " + (lock ? "locked" : "unlocked") + " successfully."));
        } catch(Exception e) {
            return ResponseEntity.status(500).body(Map.of("error", "Failed to update assessment status."));
        }
    }

    // ------------------ CANDIDATE RESULTS ------------------
    @GetMapping("/candidates/results")
    public ResponseEntity<?> getAllCandidateResults(HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        List<Candidate> candidates = candidateService.findAll();
        List<Map<String, Object>> results = new ArrayList<>();

        for (Candidate c : candidates) {
            if (c.getAssessmentTaken() != null && c.getAssessmentTaken()) {
                Map<String, Object> data = new HashMap<>();
                data.put("candidateId", c.getId());
                data.put("fullName", c.getFullName());
                data.put("email", c.getEmail());
                data.put("badge", c.getBadge());
                data.put("detailedResults", assessmentResultService.getCandidateResults(c.getId()));
                results.add(data);
            }
        }
        return ResponseEntity.ok(Map.of("results", results));
    }

    @GetMapping("/candidates/{candidateId}/results")
    public ResponseEntity<?> getSingleCandidateResults(@PathVariable Long candidateId, HttpSession session) {
        Hr hr = (Hr) session.getAttribute("hr");
        if (hr == null)
            return ResponseEntity.status(401).body(Map.of("error", "Not logged in"));

        return ResponseEntity.ok(Map.of(
                "results", assessmentResultService.getCandidateResults(candidateId)));
    }

    // ------------------ LOGOUT ------------------
    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.ok(Map.of("message", "Logged out"));
    }

    // ------------------ SERVE FILE ------------------
    @GetMapping("/file/{filename:.+}")
    public ResponseEntity<Resource> serveFile(@PathVariable String filename) {
        try {
            Path filePath = uploadDir.resolve(filename).normalize();
            Resource resource = new UrlResource(filePath.toUri());
            if (!resource.exists())
                return ResponseEntity.notFound().build();

            String contentType = Files.probeContentType(filePath);
            if (contentType == null)
                contentType = "application/octet-stream";

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "inline; filename=\"" + resource.getFilename() + "\"")
                    .body(resource);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }
}
