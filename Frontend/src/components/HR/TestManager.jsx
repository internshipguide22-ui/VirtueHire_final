import React, { useState, useEffect, useCallback, useRef } from 'react';
import Papa from 'papaparse';
import api from '../../services/api';
import './TestManager.css';

/* ── Toast Notification ─────────────────────────────────── */
const Toast = ({ toasts, remove }) => (
  <div className="tm-toast-stack">
    {toasts.map(t => (
      <div key={t.id} className={`tm-toast tm-toast-${t.type}`}>
        <i className={t.type === 'success' ? 'fas fa-check-circle' : t.type === 'error' ? 'fas fa-times-circle' : 'fas fa-info-circle'} />
        <span>{t.message}</span>
        <button className="tm-toast-close" onClick={() => remove(t.id)}>&times;</button>
      </div>
    ))}
  </div>
);

/* ── Upload Progress Bar ─────────────────────────────────── */
const ProgressBar = ({ progress, visible }) => {
  if (!visible) return null;
  return (
    <div className="tm-progress-wrap">
      <div className="tm-progress-bar" style={{ width: `${progress}%` }} />
      <span className="tm-progress-text">{progress}%</span>
    </div>
  );
};

/* ── Section Row in Assessment Config ────────────────────── */
const SectionRow = ({ section, index, allSections, maxAvailable, onChange, onRemove }) => (
  <div className="tm-section-row">
    <div className="tm-section-name-wrap">
      <input type="text" value={section.sectionName} readOnly className="tm-input tm-input-readonly" />
      <small className="tm-avail-hint">
        <i className="fas fa-database" /> {maxAvailable} available
      </small>
    </div>
    <div className="tm-section-ctrl">
      <label className="tm-ctrl-label">Questions</label>
      <input
        type="number" min="1" max={maxAvailable}
        value={section.questionCount}
        className="tm-input"
        onChange={e => onChange(index, 'questionCount', Math.min(parseInt(e.target.value) || 1, maxAvailable))}
      />
    </div>
    <div className="tm-section-ctrl">
      <label className="tm-ctrl-label">Minutes</label>
      <input
        type="number" min="1"
        value={section.timeLimit}
        className="tm-input"
        onChange={e => onChange(index, 'timeLimit', parseInt(e.target.value) || 1)}
      />
    </div>
    <button className="tm-btn-remove" title="Remove section" onClick={() => onRemove(index)}>
      <i className="fas fa-times" />
    </button>
  </div>
);

/* ============================================================
   MAIN COMPONENT
   ============================================================ */
const TestManager = ({ hr, onSuccess }) => {
  const toastId = useRef(0);
  const [toasts, setToasts] = useState([]);

  /* ---------- helpers ---------- */
  const addToast = (message, type = 'success') => {
    const id = ++toastId.current;
    setToasts(prev => [...prev, { id, message, type }]);
    setTimeout(() => removeToast(id), 5000);
  };
  const removeToast = (id) => setToasts(prev => prev.filter(t => t.id !== id));

  /* ---------- shared state ---------- */
  const [allSubjects, setAllSubjects] = useState([]);

  const fetchSubjects = useCallback(async () => {
    try {
      const res = await api.get('/hrs/subjects', { withCredentials: true });
      setAllSubjects(res.data.subjects || []);
    } catch { /* silent */ }
  }, []);

  useEffect(() => { fetchSubjects(); }, [fetchSubjects]);

  /* =====================================================
     SECTION 1 — QUESTION BANK UPLOAD
     ===================================================== */
  const [file, setFile] = useState(null);
  const [isDragging, setIsDragging] = useState(false);
  const [uploadTestName, setUploadTestName] = useState('');
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [uploadStatus, setUploadStatus] = useState(null); // {ok, count, sections}

  const handleDrag = useCallback(e => {
    e.preventDefault(); e.stopPropagation();
    if (e.type === 'dragenter' || e.type === 'dragover') setIsDragging(true);
    else setIsDragging(false);
  }, []);

  const handleDrop = useCallback(e => {
    e.preventDefault(); e.stopPropagation();
    setIsDragging(false);
    const f = e.dataTransfer.files?.[0];
    if (f) validateAndSetFile(f);
  }, []);

  const validateAndSetFile = (f) => {
    if (!f.name.endsWith('.csv') && f.type !== 'text/csv') {
      addToast('Please upload a valid .csv file.', 'error'); return;
    }
    setFile(f);
    setUploadStatus(null);
  };

  /* Client-side CSV validation */
  const validateCSV = (content) => {
    return new Promise((resolve, reject) => {
      Papa.parse(content, {
        header: true, skipEmptyLines: true,
        complete: (results) => {
          const required = ['subject', 'text', 'option1', 'option2', 'option3', 'option4', 'correctAnswer'];
          const headers = Object.keys(results.data[0] || {}).map(h => h.trim().toLowerCase());
          const missing = required.filter(r => !headers.includes(r.toLowerCase()));
          if (missing.length > 0) {
            reject(`Missing required columns: ${missing.join(', ')}`);
            return;
          }
          const badRows = results.data.filter(row =>
            !row.subject?.trim() || !row.text?.trim() ||
            !row.option1?.trim() || !row.option2?.trim() ||
            !row.option3?.trim() || !row.option4?.trim() ||
            !row.correctAnswer?.trim()
          );
          if (badRows.length > 0) {
            reject(`${badRows.length} row(s) have empty or missing values.`);
            return;
          }
          const sections = [...new Set(results.data.map(r => r.subject?.trim()).filter(Boolean))];
          resolve({ count: results.data.length, sections });
        },
        error: (err) => reject(err.message)
      });
    });
  };

  const handleUploadCSV = async () => {
    if (!file) { addToast('Please select a CSV file first.', 'error'); return; }

    setUploading(true);
    setUploadProgress(10);
    setUploadStatus(null);

    try {
      // Validate first
      const text = await file.text();
      let meta;
      try {
        meta = await validateCSV(text);
      } catch (valErr) {
        addToast(`Invalid CSV Format — ${valErr}`, 'error');
        setUploadStatus({ ok: false, message: `Invalid CSV: ${valErr}` });
        setUploading(false);
        setUploadProgress(0);
        return;
      }

      setUploadProgress(40);

      const formData = new FormData();
      formData.append('file', file);
      formData.append('testName', uploadTestName || meta.sections[0] || 'General');

      await api.post('/hrs/questions/upload-csv', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
        withCredentials: true,
        onUploadProgress: (e) => {
          if (e.total) setUploadProgress(40 + Math.round((e.loaded / e.total) * 50));
        }
      });

      setUploadProgress(100);
      setUploadStatus({ ok: true, count: meta.count, sections: meta.sections });
      addToast(`Upload Successful! ${meta.count} questions uploaded. Sections: ${meta.sections.join(', ')}`, 'success');
      fetchSubjects();
      setFile(null);
      setUploadTestName('');
    } catch (err) {
      const msg = err.response?.data?.error || 'Upload failed. Please try again.';
      addToast(msg, 'error');
      setUploadStatus({ ok: false, message: msg });
    } finally {
      setUploading(false);
      setTimeout(() => setUploadProgress(0), 1500);
    }
  };

  /* =====================================================
     SECTION 2 — ASSESSMENT CREATION
     ===================================================== */
  const [assessmentName, setAssessmentName] = useState('');
  const [selectedSubject, setSelectedSubject] = useState('');
  const [availableSections, setAvailableSections] = useState([]);  // from DB
  const [chosenSections, setChosenSections] = useState([]);         // in table
  const [sectionToAdd, setSectionToAdd] = useState('');
  const [loadingSections, setLoadingSections] = useState(false);
  const [savingAssessment, setSavingAssessment] = useState(false);

  const fetchSections = async (subject) => {
    if (!subject) { setAvailableSections([]); setChosenSections([]); return; }
    setLoadingSections(true);
    try {
      const res = await api.get(`/hrs/questions/sections?subject=${encodeURIComponent(subject)}`, { withCredentials: true });
      const secs = res.data.sections || [];
      setAvailableSections(secs);
      // Auto-load all sections into config table
      setChosenSections(secs.map(s => ({
        sectionNumber: s.level,
        sectionName: s.sectionName,
        questionCount: Math.min(10, s.availableQuestions),
        timeLimit: 10,
        maxAvailable: s.availableQuestions
      })));
    } catch {
      addToast('Failed to fetch sections from Question Bank.', 'error');
    } finally {
      setLoadingSections(false);
    }
  };

  const addSection = () => {
    if (!sectionToAdd) return;
    const already = chosenSections.find(s => s.sectionName === sectionToAdd);
    if (already) { addToast('Section already added.', 'error'); return; }
    const found = availableSections.find(s => s.sectionName === sectionToAdd);
    if (!found) return;
    setChosenSections(prev => [...prev, {
      sectionNumber: found.level,
      sectionName: found.sectionName,
      questionCount: Math.min(10, found.availableQuestions),
      timeLimit: 10,
      maxAvailable: found.availableQuestions
    }]);
    setSectionToAdd('');
  };

  const updateSection = (i, field, value) => {
    setChosenSections(prev => {
      const copy = [...prev];
      copy[i] = { ...copy[i], [field]: value };
      return copy;
    });
  };

  const removeSection = (i) => {
    setChosenSections(prev => prev.filter((_, idx) => idx !== i));
  };

  const handleSaveAssessment = async () => {
    if (!assessmentName.trim()) { addToast('Please enter an assessment name.', 'error'); return; }
    if (!selectedSubject) { addToast('Please select a subject bank.', 'error'); return; }
    if (chosenSections.length === 0) { addToast('Please add at least one section.', 'error'); return; }

    setSavingAssessment(true);
    try {
      const payload = chosenSections.map(c => ({
        sectionNumber: c.sectionNumber,
        sectionName: c.sectionName,
        timeLimit: c.timeLimit,
        questionCount: c.questionCount,
        subject: selectedSubject
      }));
      await api.post('/hrs/assessments/create', payload, { withCredentials: true });
      addToast(`Assessment "${assessmentName}" created successfully!`, 'success');
      if (onSuccess) onSuccess();
      setAssessmentName('');
      setSelectedSubject('');
      setChosenSections([]);
      setAvailableSections([]);
    } catch (err) {
      addToast(err.response?.data?.error || 'Failed to save assessment.', 'error');
    } finally {
      setSavingAssessment(false);
    }
  };

  /* ─────────────────────────────────────────────────────────
     RENDER
     ───────────────────────────────────────────────────────── */
  return (
    <div className="tm-page">
      <Toast toasts={toasts} remove={removeToast} />

      {/* ── PAGE TITLE ── */}
      <div className="tm-page-header">
        <h2 className="tm-page-title">
          <i className="fas fa-tasks" /> Manage Tests
        </h2>
        <p className="tm-page-sub">Upload questions to the Question Bank and create assessments for candidates.</p>
      </div>

      {/* ════════════════════════════════════════════════════
          SECTION 1 — QUESTION BANK UPLOAD
          ════════════════════════════════════════════════════ */}
      <div className="tm-card tm-card-upload">
        <div className="tm-card-head">
          <div className="tm-card-icon tm-icon-blue">
            <i className="fas fa-cloud-upload-alt" />
          </div>
          <div>
            <h3 className="tm-card-title">Question Bank Upload</h3>
            <p className="tm-card-desc">Upload a CSV file containing questions for multiple sections in one go.</p>
          </div>
        </div>

        {/* CSV Format Box */}
        <div className="tm-format-box">
          <div className="tm-format-header">
            <i className="fas fa-file-csv" /> CSV Format Required
          </div>
          <div className="tm-format-code">
            subject,text,option1,option2,option3,option4,correctAnswer
          </div>
          <div className="tm-format-examples">
            <div className="tm-format-row"><span className="tm-tag tm-tag-aptitude">Aptitude</span>What is 5+5?, 8, 9, 10, 11, <strong>10</strong></div>
            <div className="tm-format-row"><span className="tm-tag tm-tag-vocab">Vocabulary</span>Meaning of Abundant?, Scarce, Plenty, Rare, None, <strong>Plenty</strong></div>
            <div className="tm-format-row"><span className="tm-tag tm-tag-tech">Technical</span>What is JVM?, Java Virtual Machine, Java Vendor..., <strong>Java Virtual Machine</strong></div>
          </div>
          <p className="tm-format-note"><i className="fas fa-lightbulb" /> One file can contain <strong>thousands of rows</strong> with multiple subjects (Aptitude, Vocabulary, Technical, etc.).</p>
        </div>

        {/* Optional Subject Name */}
        <div className="tm-field-group">
          <label className="tm-label">Target Subject Name <span className="tm-optional">(optional fallback)</span></label>
          <input
            type="text"
            className="tm-input"
            placeholder="e.g., Java Backend Pool, Python Test"
            value={uploadTestName}
            onChange={e => setUploadTestName(e.target.value)}
          />
        </div>

        {/* Drag & Drop Zone */}
        <div
          className={`tm-dropzone ${isDragging ? 'tm-dropzone-drag' : ''} ${file ? 'tm-dropzone-filled' : ''}`}
          onDragEnter={handleDrag} onDragLeave={handleDrag}
          onDragOver={handleDrag} onDrop={handleDrop}
          onClick={() => document.getElementById('tm-file-input').click()}
        >
          <input id="tm-file-input" type="file" accept=".csv" hidden
            onChange={e => { if (e.target.files[0]) validateAndSetFile(e.target.files[0]); e.target.value = ''; }}
          />
          {file ? (
            <div className="tm-drop-filled">
              <i className="fas fa-file-csv tm-file-icon" />
              <div>
                <p className="tm-file-name">{file.name}</p>
                <p className="tm-file-size">{(file.size / 1024).toFixed(1)} KB</p>
              </div>
              <button className="tm-remove-file" onClick={e => { e.stopPropagation(); setFile(null); setUploadStatus(null); }}>
                <i className="fas fa-times" />
              </button>
            </div>
          ) : (
            <div className="tm-drop-empty">
              <i className="fas fa-cloud-upload-alt tm-drop-icon" />
              <p className="tm-drop-main">Drag and drop your CSV file here</p>
              <p className="tm-drop-sub">or <span className="tm-drop-link">click to browse</span></p>
              <div className="tm-drop-badge">Supported Format: CSV</div>
            </div>
          )}
        </div>

        {/* Progress Bar */}
        <ProgressBar progress={uploadProgress} visible={uploading} />

        {/* Upload Status */}
        {uploadStatus && (
          <div className={`tm-status-box ${uploadStatus.ok ? 'tm-status-ok' : 'tm-status-err'}`}>
            {uploadStatus.ok ? (
              <>
                <i className="fas fa-check-circle" />
                <div>
                  <strong>Upload Successful</strong>
                  <p>Total Questions Uploaded: <strong>{uploadStatus.count}</strong></p>
                  <p>Sections Detected: <strong>{uploadStatus.sections.join(', ')}</strong></p>
                </div>
              </>
            ) : (
              <>
                <i className="fas fa-exclamation-triangle" />
                <div>
                  <strong>Invalid CSV Format</strong>
                  <p>{uploadStatus.message}</p>
                  <p>Please check the CSV structure and try again.</p>
                </div>
              </>
            )}
          </div>
        )}

        <button
          className="tm-btn tm-btn-primary"
          onClick={handleUploadCSV}
          disabled={!file || uploading}
        >
          {uploading
            ? <><i className="fas fa-spinner fa-spin" /> Uploading...</>
            : <><i className="fas fa-upload" /> Upload CSV</>}
        </button>
      </div>

      {/* ════════════════════════════════════════════════════
          SECTION 2 — ASSESSMENT CREATION
          ════════════════════════════════════════════════════ */}
      <div className="tm-card tm-card-assessment">
        <div className="tm-card-head">
          <div className="tm-card-icon tm-icon-indigo">
            <i className="fas fa-clipboard-list" />
          </div>
          <div>
            <h3 className="tm-card-title">Assessment Creation</h3>
            <p className="tm-card-desc">Create assessments using sections already stored in the Question Bank.</p>
          </div>
        </div>

        {/* Assessment Name */}
        <div className="tm-field-group">
          <label className="tm-label">Assessment Name <span className="tm-required">*</span></label>
          <input
            type="text"
            className="tm-input tm-input-lg"
            placeholder="e.g., Java Backend Test, Full Stack Developer Test"
            value={assessmentName}
            onChange={e => setAssessmentName(e.target.value)}
          />
        </div>

        {/* Subject Bank Selector */}
        <div className="tm-field-group">
          <label className="tm-label">Select Question Bank <span className="tm-required">*</span></label>
          <p className="tm-field-hint"><i className="fas fa-info-circle" /> Sections are dynamically populated from the Question Bank database based on your selection.</p>
          <select
            className="tm-input"
            value={selectedSubject}
            onChange={e => { setSelectedSubject(e.target.value); fetchSections(e.target.value); }}
          >
            <option value="">-- Select a Subject Bank --</option>
            {allSubjects.map(s => <option key={s} value={s}>{s}</option>)}
          </select>
        </div>

        {loadingSections && (
          <div className="tm-loading-sections">
            <i className="fas fa-spinner fa-spin" /> Loading sections from database...
          </div>
        )}

        {/* Section Configuration Table */}
        {chosenSections.length > 0 && (
          <div className="tm-config-table-wrap">
            <div className="tm-config-table-header">
              <span>Section</span>
              <span>Number of Questions</span>
              <span>Time (minutes)</span>
              <span>Remove</span>
            </div>
            {chosenSections.map((sec, i) => (
              <SectionRow
                key={i}
                section={sec}
                index={i}
                allSections={availableSections}
                maxAvailable={sec.maxAvailable}
                onChange={updateSection}
                onRemove={removeSection}
              />
            ))}
          </div>
        )}

        {/* Add Section Row */}
        {availableSections.length > 0 && (
          <div className="tm-add-section-row">
            <select
              className="tm-input"
              value={sectionToAdd}
              onChange={e => setSectionToAdd(e.target.value)}
            >
              <option value="">-- Add a section --</option>
              {availableSections
                .filter(s => !chosenSections.some(c => c.sectionName === s.sectionName))
                .map(s => (
                  <option key={s.sectionName} value={s.sectionName}>
                    {s.sectionName} ({s.availableQuestions} available)
                  </option>
                ))}
            </select>
            <button className="tm-btn tm-btn-outline" onClick={addSection} disabled={!sectionToAdd}>
              <i className="fas fa-plus" /> Add Section
            </button>
          </div>
        )}

        {/* Save Button */}
        <div className="tm-save-row">
          <button
            className="tm-btn tm-btn-success"
            onClick={handleSaveAssessment}
            disabled={savingAssessment || chosenSections.length === 0}
          >
            {savingAssessment
              ? <><i className="fas fa-spinner fa-spin" /> Saving...</>
              : <><i className="fas fa-save" /> Save Assessment Settings</>}
          </button>
        </div>
      </div>
    </div>
  );
};

export default TestManager;
