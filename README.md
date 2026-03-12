# VirtueHire — Recruitment Assessment Platform

A full-stack online recruitment assessment platform that allows **HR teams** to upload questions, create assessments, and track candidate performance — and **candidates** to take section-based timed exams.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Frontend | React 18, React Router v6, Axios, PapaParse, Lucide React |
| Backend | Spring Boot 3.1.4, Spring Data JPA, Spring Mail |
| Database | MySQL 8 |
| CSV Parsing | Apache Commons CSV |
| Build | Maven (backend), npm (frontend) |

---

## Project Structure

```
Virtue-Candidate/
├── src/                            # Spring Boot backend
│   └── main/java/com/virtuehire/
│       ├── controller/             # REST controllers (HR, Candidate, Assessment, Admin)
│       ├── model/                  # JPA entities (Candidate, HR, Question, AssessmentConfig...)
│       ├── repository/             # Spring Data repositories
│       └── service/                # Business logic
├── Frontend/                       # React frontend
│   └── src/
│       ├── components/
│       │   ├── HR/                 # HR Dashboard, TestManager, LiveAssessments
│       │   ├── assessment/         # AssessmentInstructions, AssessmentLevel, CoursesDashboard
│       │   ├── Candidate/          # Candidate Welcome, Profile pages
│       │   ├── Admin/              # Admin Dashboard, Candidate Management
│       │   └── Payment/            # Payment Plans, History
│       ├── pages/                  # Top-level route pages
│       └── services/api.js         # Axios base instance
├── pom.xml
└── dummy-test.csv                  # Sample CSV for testing uploads
```

---

## Getting Started

### Prerequisites

- Java 17+
- Node.js 18+
- MySQL 8 running locally
- Maven 3.8+

### 1. Database Setup

Create a MySQL database and configure `src/main/resources/application.properties`:

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/virtuehire
spring.datasource.username=your_username
spring.datasource.password=your_password
spring.jpa.hibernate.ddl-auto=update
spring.mail.username=your_gmail@gmail.com
spring.mail.password=your_app_password
file.upload-dir=./uploads
```

### 2. Run the Backend

```bash
cd Virtue-Candidate
mvn spring-boot:run
```

Backend starts on **http://localhost:8081**

### 3. Run the Frontend

```bash
cd Virtue-Candidate/Frontend
npm install
npm start
```

Frontend starts on **http://localhost:3000**

---

## Features

### HR Dashboard (`/hr/dashboard`)

#### Question Bank Upload
- Upload thousands of questions via a single CSV file
- CSV supports multiple sections (Aptitude, Vocabulary, Technical, etc.) in one file
- Drag-and-drop upload with progress indicator
- Client-side CSV validation before upload
- Success toast showing total questions uploaded and detected sections

**CSV Format:**
```
subject,text,option1,option2,option3,option4,correctAnswer
Aptitude,What is 5+5?,8,9,10,11,10
Vocabulary,Meaning of Abundant?,Scarce,Plenty,Rare,None,Plenty
Technical,What is JVM?,Java Virtual Machine,...,Java Virtual Machine
```

#### Assessment Creation
- Create named assessments (e.g. "Java Backend Test")
- Select sections dynamically populated from the Question Bank database
- Configure **number of questions** and **time limit** per section
- Sections auto-fill on subject selection; individual sections can be added/removed

---

### Candidate Assessment Flow (`/courses`)

```
Dashboard → Start Test → Instructions Page → Agree & Start → Section-by-section Exam
```

**Instructions Page** (`/assessment/instructions/:subject/:level`)
- Displays exam metadata (candidate, subject, section, questions, time)
- General Instructions, Important Rules, Technical Requirements, Security Notice
- Candidate Agreement checkbox required before starting
- Enters fullscreen mode on Start

**Exam Page** (`/assessment/:subject/:level`)
- One section at a time with a countdown timer
- Question navigator panel on the left
- Auto-submits when the timer expires
- Navigates automatically to the next section on completion

---

## Key API Endpoints

### HR APIs

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/hrs/login` | HR login |
| `POST` | `/api/hrs/register` | HR registration |
| `POST` | `/api/hrs/questions/upload-csv` | Upload questions CSV |
| `GET`  | `/api/hrs/subjects` | List all uploaded subjects |
| `GET`  | `/api/hrs/questions/sections?subject=X` | Get sections for a subject |
| `GET`  | `/api/hrs/questions/bank?subject=X` | View questions for a subject |
| `POST` | `/api/hrs/assessments/create` | Create / save assessment config |
| `GET`  | `/api/hrs/assessments` | List all live assessments |
| `DELETE` | `/api/hrs/assessments/:subject` | Delete an assessment |
| `GET`  | `/api/hrs/candidates` | List all candidates |
| `GET`  | `/api/hrs/candidates/results` | View all assessment results |

### Assessment APIs (Candidate)

| Method | Path | Description |
|---|---|---|
| `GET`  | `/api/assessment/subjects` | Get all assessable subjects |
| `GET`  | `/api/assessment/status/:subject` | Candidate's progress for a subject |
| `GET`  | `/api/assessment/:subject/level/:level` | Fetch questions for a section |
| `POST` | `/api/assessment/:subject/submit/:level` | Submit answers for a section |

---

## Sample CSV for Testing

A sample `dummy-test.csv` is included at the project root:

```csv
subject,text,option1,option2,option3,option4,correctAnswer
Aptitude,What is 2+2?,3,4,5,6,4
Aptitude,What is the capital of France?,London,Berlin,Paris,Rome,Paris
Technical,What does HTML stand for?,Hyper Text Markup Language,...,Hyper Text Markup Language
Technical,Which language runs in a web browser?,Java,C,Python,JavaScript,JavaScript
```

---

## User Roles

| Role | Access |
|---|---|
| **Candidate** | Register, take section-based assessments, view results |
| **HR** | Upload questions, create assessments, view candidate results |
| **Admin** | Manage HR approvals, candidates, payments, questions |

---

## License

This project is intended for internal recruitment use by VirtueHire. All rights reserved.
