package com.virtuehire.service;

import com.virtuehire.model.Candidate;
import com.virtuehire.repository.CandidateRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class CandidateService {

    private final CandidateRepository repo;

    @Autowired
    private JavaMailSender mailSender;

    private Map<String, String> resetCodes = new HashMap<>();

    public CandidateService(CandidateRepository repo) {
        this.repo = repo;
    }

    public Candidate save(Candidate c) {
        return repo.save(c);
    }

    public List<Candidate> findAll() {
        return repo.findAll();
    }

    public Optional<Candidate> findById(Long id) {
        return repo.findById(id);
    }

    // ------------------- LOGIN -------------------
    public Candidate login(String email, String password) {
        if (email == null || password == null)
            return null;

        return repo.login(email.trim(), password.trim())
                .orElse(null);
    }

    // ------------------- RESET PASSWORD -------------------
    public void sendResetMail(String email) {
        Candidate candidate = repo.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Email not found"));

        String code = String.valueOf(new Random().nextInt(900000) + 100000); // 6 digit numeric code
        resetCodes.put(email, code);

        sendEmail(email, "VirtueHire Password Reset",
                "Hello " + candidate.getFullName() + ",\n\n"
                        + "Use this code to reset your password: " + code + "\n\n"
                        + "Thank you,\nVirtueHire Team");
    }

    public void sendVerificationMail(Candidate candidate) {
        String code = String.valueOf(new Random().nextInt(900000) + 100000);
        candidate.setVerificationCode(code);
        repo.save(candidate);

        sendEmail(candidate.getEmail(), "VirtueHire Email Verification",
                "Hello " + candidate.getFullName() + ",\n\n"
                        + "Thank you for registering. Please use the following code to verify your email address:\n\n"
                        + "Verification Code: " + code + "\n\n"
                        + "Thank you,\nVirtueHire Team");
    }

    private void sendEmail(String to, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
    }

    public void resetPassword(String email, String code, String newPassword) {
        if (!resetCodes.containsKey(email) || !resetCodes.get(email).equals(code)) {
            throw new RuntimeException("Invalid or expired reset code");
        }

        Candidate candidate = repo.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Candidate not found"));

        candidate.setPassword(newPassword);
        repo.save(candidate);

        resetCodes.remove(email);
    }

    public boolean verifyEmail(String email, String code) {
        Candidate candidate = repo.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Candidate not found"));

        if (candidate.getVerificationCode() != null && candidate.getVerificationCode().equals(code)) {
            candidate.setApproved(true); // Verification automatically approves them for login
            candidate.setVerificationCode(null);
            repo.save(candidate);
            return true;
        }
        return false;
    }

    // // ------------------- OTHER METHODS -------------------
    // public List<Candidate> findByApprovedFalse() {
    // return repo.findAll().stream()
    // .filter(c -> Boolean.FALSE.equals(c.getApproved()))
    // .collect(Collectors.toList());
    // }
    //
    // public List<Candidate> searchCandidates(String name, String city, Integer
    // year) {
    // return repo.findAll().stream()
    // .filter(c -> (name == null ||
    // c.getFullName().toLowerCase().contains(name.toLowerCase())) &&
    // (city == null || (c.getCity() != null && c.getCity().equalsIgnoreCase(city)))
    // &&
    // (year == null || (c.getYearOfGraduation() != null &&
    // c.getYearOfGraduation().equals(year))))
    // .collect(Collectors.toList());
    // }
    // }
    // ------------------- FIND UNAPPROVED -------------------
    public List<Candidate> findByApprovedFalse() {
        return repo.findAll().stream()
                .filter(c -> Boolean.FALSE.equals(c.getApproved()))
                .collect(Collectors.toList());
    }

    // ------------------- SEARCH BY NAME, CITY, YEAR -------------------
    public List<Candidate> searchCandidates(String name, String city, Integer year) {
        return repo.findAll().stream()
                .filter(c -> (name == null || c.getFullName().toLowerCase().contains(name.toLowerCase())) &&
                        (city == null || (c.getCity() != null && c.getCity().equalsIgnoreCase(city))) &&
                        (year == null || (c.getYearOfGraduation() != null && c.getYearOfGraduation().equals(year))))
                .collect(Collectors.toList());
    }

    // ------------------- SEARCH CANDIDATES FOR HR FILTER -------------------
    public List<Candidate> searchCandidatesForHr(String skills, String experienceLevel, Integer minScore) {
        return repo.findAll().stream()
                .filter(c -> (skills == null || (c.getSkills() != null &&
                        c.getSkills().toLowerCase().contains(skills.toLowerCase()))))
                .filter(c -> (experienceLevel == null || (c.getExperienceLevel() != null &&
                        c.getExperienceLevel().equalsIgnoreCase(experienceLevel))))
                .filter(c -> (minScore == null || (c.getScore() != null &&
                        c.getScore() >= minScore)))
                .collect(Collectors.toList());
    }

}